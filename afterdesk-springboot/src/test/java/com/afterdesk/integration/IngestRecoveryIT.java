package com.afterdesk.integration;

import com.afterdesk.modules.knowledge.application.ingest.KbFailureService;
import com.afterdesk.modules.knowledge.application.KbService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.concurrent.Callable;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 摄取恢复全链路（ticket #11b / PRD T6.2）：解析失败 → 本地重试耗尽 → Recoverer 落 FAILED
 * → broker 投 DLX → 死信消费者落失败表 → 手动重试（resolved 翻转+重投）→ 再失败产生第二条记录。
 * 真容器 broker（RabbitMQContainer），断言的是 DLQ 链路落库后的可观察状态；
 * 重试退避 1s/2s/4s，整体等待上限 45s。
 */
class IngestRecoveryIT extends AbstractIntegrationTest {

    @Autowired
    private KbService kbService;

    @Autowired
    private KbFailureService failureService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void exhaustedRetriesLandInDlqAndManualRetryRefails() throws Exception {
        // 准备一篇「文件不存在」的文档：解析必然抛「源文件不存在」，触发完整重试→死信链路
        jdbc.update("INSERT INTO kb_document (title, category, source_type, file_name, file_hash, file_url, status, chunk_count, created_by) "
                + "VALUES ('DLQ-IT 文档', 'IT', 'UPLOAD', 'dlq-it.md', 'ITDLQHASH001', '/tmp/not-exist-dlq-it.md', 'PENDING', 0, 999908)");
        Long docId = jdbc.queryForObject(
                "SELECT id FROM kb_document WHERE file_hash = 'ITDLQHASH001'", Long.class);

        // 投递解析任务（无事务上下文 → 立即派发）
        kbService.dispatch(docId);

        // ① 重试耗尽后：文档 FAILED，parse_error 是统一的中文口径（源文件不存在：路径）
        waitFor(() -> "FAILED".equals(jdbc.queryForObject(
                "SELECT status FROM kb_document WHERE id = ?", String.class, docId)));
        String parseError = jdbc.queryForObject(
                "SELECT parse_error FROM kb_document WHERE id = ?", String.class, docId);
        assertThat(parseError).contains("源文件不存在");

        // ② 死信消费者已落失败表（attempts=3，未解决）
        waitFor(() -> countFailures(docId) >= 1);
        Long firstFailureId = jdbc.queryForObject(
                "SELECT id FROM kb_ingest_failure WHERE document_id = ? ORDER BY id ASC LIMIT 1", Long.class, docId);

        // ③ 手动重试：原记录 resolved=1，文档重置 PENDING 并重投
        failureService.retry(firstFailureId);
        assertThat(jdbc.queryForObject(
                "SELECT resolved FROM kb_ingest_failure WHERE id = ?", Integer.class, firstFailureId)).isEqualTo(1);
        waitFor(() -> "FAILED".equals(jdbc.queryForObject(
                "SELECT status FROM kb_document WHERE id = ?", String.class, docId)));

        // ④ 再失败：产生第二条失败记录（文件仍不存在），链路可循环自救
        waitFor(() -> countFailures(docId) >= 2);
        Integer unresolved = jdbc.queryForObject(
                "SELECT COUNT(*) FROM kb_ingest_failure WHERE document_id = ? AND resolved = 0",
                Integer.class, docId);
        assertThat(unresolved).isEqualTo(1);
    }

    private int countFailures(Long docId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM kb_ingest_failure WHERE document_id = ?", Integer.class, docId);
        return n == null ? 0 : n;
    }

    /** 异步链路轮询（重试退避最长 ~7s + 消费时延），超时抛断言失败 */
    private void waitFor(Callable<Boolean> condition) {
        long deadline = System.currentTimeMillis() + 45_000;
        Supplier<Boolean> safe = () -> {
            try {
                return condition.call();
            } catch (Exception e) {
                return false;
            }
        };
        while (System.currentTimeMillis() < deadline) {
            if (safe.get()) return;
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        assertThat(safe.get()).as("等待条件超时（45s）").isTrue();
    }
}
