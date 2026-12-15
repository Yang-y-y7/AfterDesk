package com.afterdesk.integration;

import com.afterdesk.modules.conversation.application.TransferService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 会话状态机并发守卫（ticket #05 / PRD T2.1/R15）：两坐席并发接管同一会话，
 * 只有 CAS 命中的那个成功——失败的那个得到明确冲突，数据库状态与 agentId 归胜者。
 * 这是「真并发集成」用例（Spec Testing #2：单线程测不出 CAS 退化），依赖 02 的容器化测试库。
 */
class ConversationStateGuardIT extends AbstractIntegrationTest {

    @Autowired
    private TransferService transferService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void concurrentAcceptByTwoAgentsOnlyOneWins() throws Exception {
        // 准备：两个坐席 + 一个 WAITING 会话（唯一编号，上下文重建后 schema 已清）
        jdbc.update("INSERT INTO sys_user (username, password, nickname, role, agent_status, max_concurrent) "
                + "VALUES ('agent_it_a', 'x', '坐席A', 'AGENT', 'ONLINE', 5)");
        jdbc.update("INSERT INTO sys_user (username, password, nickname, role, agent_status, max_concurrent) "
                + "VALUES ('agent_it_b', 'x', '坐席B', 'AGENT', 'ONLINE', 5)");
        jdbc.update("INSERT INTO chat_session (session_no, user_id, status, priority, unread_for_agent) "
                + "VALUES ('IT-SESS-GUARD', 999901, 'WAITING', 0, 0)");

        Long agentA = jdbc.queryForObject("SELECT id FROM sys_user WHERE username = 'agent_it_a'", Long.class);
        Long agentB = jdbc.queryForObject("SELECT id FROM sys_user WHERE username = 'agent_it_b'", Long.class);
        Long sessionId = jdbc.queryForObject(
                "SELECT id FROM chat_session WHERE session_no = 'IT-SESS-GUARD'", Long.class);

        // 两线程同一瞬间起跑，最大化 CAS 冲突概率
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<?> fa = pool.submit(() -> runAccept(transferService, agentA, sessionId, ready, go, wins, conflicts));
        Future<?> fb = pool.submit(() -> runAccept(transferService, agentB, sessionId, ready, go, wins, conflicts));
        go.countDown();
        fa.get(15, TimeUnit.SECONDS);
        fb.get(15, TimeUnit.SECONDS);
        pool.shutdownNow();

        // 断言：恰好一个赢家；落败方收到明确冲突
        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);

        // 数据库终态归胜者：状态 AGENT、agent_id 与胜者一致
        String status = jdbc.queryForObject(
                "SELECT status FROM chat_session WHERE id = ?", String.class, sessionId);
        Long winnerAgentId = jdbc.queryForObject(
                "SELECT agent_id FROM chat_session WHERE id = ?", Long.class, sessionId);
        assertThat(status).isEqualTo("AGENT");
        assertThat(winnerAgentId).isIn(agentA, agentB);

        // 胜者的接待计数 +1（并发守卫不会造成重复接管）
        Integer serving = jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_session WHERE agent_id = ? AND status = 'AGENT'",
                Integer.class, winnerAgentId);
        assertThat(serving).isEqualTo(1);
    }

    private void runAccept(TransferService service, Long agentId, Long sessionId,
                           CountDownLatch ready, CountDownLatch go,
                           AtomicInteger wins, AtomicInteger conflicts) {
        try {
            ready.countDown();
            go.await(10, TimeUnit.SECONDS);
            service.accept(agentId, sessionId);
            wins.incrementAndGet();
        } catch (org.springframework.dao.DataAccessException
                 | com.afterdesk.platform.exception.BizException e) {
            // CAS 落败方：冲突异常（BizException）或死锁回滚（DataAccessException 均视为未成功接管）
            conflicts.incrementAndGet();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // 其余异常视为冲突（接管未成功）
            conflicts.incrementAndGet();
        }
    }
}
