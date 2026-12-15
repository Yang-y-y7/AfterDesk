package com.afterdesk.modules.knowledge.application.ingest;

import com.afterdesk.modules.knowledge.application.KbService;
import com.afterdesk.modules.knowledge.application.DocumentRemoval;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 知识库自愈任务：
 * ① 定时扫出卡在 PENDING/PARSING/EMBEDDING 超时的文档重新投递，兜住「消息丢了 / 队列重启」；
 * ② 孤儿索引清扫（ticket #11a）：已删文档的外部索引清理失败时 chunk_count 仍 >0，
 *    按标记重放幂等删除，保证删除中断重放不残留孤儿。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KbIngestSweepJob {

    private final KbService kbService;
    private final DocumentRemoval documentRemoval;

    @Value("${afterdesk.kb.stuck-timeout-minutes:10}")
    private int timeoutMinutes;

    @Scheduled(initialDelay = 120_000, fixedDelay = 300_000)
    public void sweep() {
        try {
            int n = kbService.resweepStuck(timeoutMinutes, 20);
            if (n > 0) {
                log.info("kb ingest sweep re-dispatched {} document(s)", n);
            }
        } catch (Exception e) {
            log.error("kb ingest sweep failed", e);
        }
    }

    /** 已删文档的外部索引欠账重放（幂等，重复删空存储是 no-op） */
    @Scheduled(initialDelay = 180_000, fixedDelay = 600_000)
    public void sweepOrphans() {
        try {
            int n = documentRemoval.sweepOrphans(50);
            if (n > 0) {
                log.info("kb orphan index sweep replayed {} document(s)", n);
            }
        } catch (Exception e) {
            log.error("kb orphan sweep failed", e);
        }
    }
}
