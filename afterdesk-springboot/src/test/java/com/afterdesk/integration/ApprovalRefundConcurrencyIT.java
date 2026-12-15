package com.afterdesk.integration;

import com.afterdesk.modules.agent.application.approval.ApprovalService;
import com.afterdesk.modules.agent.adapter.persistence.ChatApproval;
import com.afterdesk.modules.aftersale.application.TicketService;
import com.afterdesk.platform.exception.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 售后资金路径三条必红用例（ticket #09 / PRD T4.2）：
 *  ① 双线程并发 approve 同一审批单 → 工单只建一张、审批单只 APPROVED 一次；
 *  ② 过期审批单：EXPIRED 独立事务落库 + 两次确认的提示语都是「已过期，请重新发起」（状态与提示语双断言）；
 *  ③ 双线程并发退款（transit REFUND）→ 退款单 1 条、钱包只加一次。
 * 真并发集成（Spec Testing #3），依赖 02 的容器化测试库；无 Docker 时整类 skipped。
 */
class ApprovalRefundConcurrencyIT extends AbstractIntegrationTest {

    @Autowired
    private ApprovalService approvalService;

    @Autowired
    private TicketService ticketService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void concurrentApproveCreatesExactlyOneTicket() throws Exception {
        jdbc.update("INSERT INTO order_main (order_no, user_id, status, total_amount, pay_amount) "
                + "VALUES ('IT-ORD-APPR', 999905, 1, 30.00, 30.00)");

        ChatApproval a = approvalService.request(999905L, 880001L,
                ApprovalService.TOOL_SUBMIT_AFTER_SALE,
                Map.of("orderNo", "IT-ORD-APPR", "type", "REFUND", "reason", "并发确认IT", "amount", 30));

        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<?> fa = pool.submit(() -> run(() -> approvalService.approve(999905L, a.getApprovalNo()), go, wins, conflicts));
        Future<?> fb = pool.submit(() -> run(() -> approvalService.approve(999905L, a.getApprovalNo()), go, wins, conflicts));
        go.countDown();
        fa.get(15, TimeUnit.SECONDS);
        fb.get(15, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);

        // 审批单只 APPROVED 一次（不可能出现双写）
        String approvalStatus = jdbc.queryForObject(
                "SELECT status FROM chat_approval WHERE approval_no = ?", String.class, a.getApprovalNo());
        assertThat(approvalStatus).isEqualTo("APPROVED");

        // 工单只建一张（双 approve 的核心危害：审批通过各建各的工单）
        Integer tickets = jdbc.queryForObject(
                "SELECT COUNT(*) FROM after_sale_ticket WHERE order_no = 'IT-ORD-APPR'", Integer.class);
        assertThat(tickets).isEqualTo(1);
    }

    @Test
    void expiredApprovalKeepsExpiredMessageOnSecondClick() throws Exception {
        jdbc.update("INSERT INTO order_main (order_no, user_id, status, total_amount, pay_amount) "
                + "VALUES ('IT-ORD-EXPIRE', 999906, 1, 10.00, 10.00)");

        ChatApproval a = approvalService.request(999906L, 880002L,
                ApprovalService.TOOL_SUBMIT_AFTER_SALE,
                Map.of("orderNo", "IT-ORD-EXPIRE", "type", "REFUND", "reason", "过期IT", "amount", 10));
        // 手动置为已过期
        jdbc.update("UPDATE chat_approval SET expire_at = DATE_SUB(NOW(), INTERVAL 1 MINUTE) WHERE approval_no = ?",
                a.getApprovalNo());

        // 第一次确认：触发过期分支，EXPIRED 用独立事务落库，抛出「已过期，请重新发起」
        AtomicReference<Exception> firstError = new AtomicReference<>();
        try {
            approvalService.approve(999906L, a.getApprovalNo());
        } catch (BizException e) {
            firstError.set(e);
        }
        assertThat(firstError.get()).isNotNull();
        assertThat(firstError.get().getMessage()).isEqualTo("审批单已过期，请重新发起");
        String firstStatus = jdbc.queryForObject(
                "SELECT status FROM chat_approval WHERE approval_no = ?", String.class, a.getApprovalNo());
        assertThat(firstStatus).isEqualTo("EXPIRED");

        // 第二次确认：修好落库后必须仍是「已过期，请重新发起」——
        // 若过期判断没前置，这里会退化成无指向的「审批单已处理」（Spec 评审必-1 的退化路径）
        AtomicReference<Exception> secondError = new AtomicReference<>();
        try {
            approvalService.approve(999906L, a.getApprovalNo());
        } catch (BizException e) {
            secondError.set(e);
        }
        assertThat(secondError.get()).isNotNull();
        assertThat(secondError.get().getMessage()).isEqualTo("审批单已过期，请重新发起");
    }

    @Test
    void concurrentRefundOfSameTicketPaysOnce() throws Exception {
        jdbc.update("INSERT INTO wallet (user_id, balance) VALUES (999907, 0.00)");
        jdbc.update("INSERT INTO order_main (order_no, user_id, status, total_amount, pay_amount) "
                + "VALUES ('IT-ORD-RFND', 999907, 1, 50.00, 50.00)");
        jdbc.update("INSERT INTO pay_record (pay_no, order_no, user_id, channel, amount, status) "
                + "VALUES ('IT-PAY-RFND', 'IT-ORD-RFND', 999907, 'BALANCE', 50.00, 'SUCCESS')");

        // 直接用服务建单 + 审批通过（单线程准备，不测并发段）
        var t = ticketService.create(999907L, 880003L, "IT-ORD-RFND", "REFUND", "并发退款IT",
                new BigDecimal("50.00"), "AI");
        jdbc.update("UPDATE after_sale_ticket SET status = 'APPROVED' WHERE ticket_no = ?", t.getTicketNo());

        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<?> fa = pool.submit(() -> run(() -> ticketService.transit(t.getId(), "REFUND", 999907L, "AGENT", "并发退款IT"), go, wins, conflicts));
        Future<?> fb = pool.submit(() -> run(() -> ticketService.transit(t.getId(), "REFUND", 999907L, "AGENT", "并发退款IT"), go, wins, conflicts));
        go.countDown();
        fa.get(15, TimeUnit.SECONDS);
        fb.get(15, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);

        // 退款单只有一条（uk_ticket 唯一键 + transit CAS 双保险）
        Integer refunds = jdbc.queryForObject(
                "SELECT COUNT(*) FROM refund_record WHERE ticket_no = ?", Integer.class, t.getTicketNo());
        assertThat(refunds).isEqualTo(1);

        // 钱包只加一次（0 + 50 = 50）
        java.math.BigDecimal wallet = jdbc.queryForObject(
                "SELECT balance FROM wallet WHERE user_id = 999907", java.math.BigDecimal.class);
        assertThat(wallet.compareTo(new java.math.BigDecimal("50.00"))).isEqualTo(0);
    }

    private void run(Runnable action, CountDownLatch go, AtomicInteger wins, AtomicInteger conflicts) {
        try {
            go.await(10, TimeUnit.SECONDS);
            action.run();
            wins.incrementAndGet();
        } catch (Exception e) {
            conflicts.incrementAndGet();
        } catch (Error e) {
            conflicts.incrementAndGet();
        }
    }
}
