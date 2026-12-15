package com.afterdesk.integration;

import com.afterdesk.modules.trade.application.OrderCommandService;
import com.afterdesk.modules.trade.application.PaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 交易域资金路径并发守卫（ticket #08 / PRD T3.2/R15）：
 *  - 双取消同一已付款订单：只有一个成功（库存只回补一次、钱包只加一次），落败方收到明确冲突；
 *  - 双支付同一待付款订单：只有一个成功（钱包只扣一次），落败方事务整体回滚（扣款不残留）。
 * 「真并发集成」用例（Spec Testing #2），依赖 02 的容器化测试库；无 Docker 时整类 skipped。
 */
class TradeConcurrencyIT extends AbstractIntegrationTest {

    @Autowired
    private OrderCommandService orderCommandService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void concurrentCancelOfPaidOrderRefundsOnce() throws Exception {
        // 准备：商品库存 5、已付款订单（数量 3）、SUCCESS 支付单、钱包余额 0
        jdbc.update("INSERT INTO catalog_product (id, category_id, name, price, original_price, stock, return_days, status) "
                + "VALUES (990001, 1, '并发取消IT商品', 10.00, 10.00, 5, 7, 1)");
        jdbc.update("INSERT INTO wallet (user_id, balance) VALUES (999903, 0.00)");
        jdbc.update("INSERT INTO order_main (order_no, user_id, status, total_amount, pay_amount) "
                + "VALUES ('IT-ORD-CANCEL', 999903, 1, 30.00, 30.00)");
        jdbc.update("INSERT INTO order_item (order_id, order_no, product_id, product_name, unit_price, quantity, return_days, amount) "
                + "VALUES ((SELECT id FROM order_main WHERE order_no = 'IT-ORD-CANCEL'), 'IT-ORD-CANCEL', 990001, '并发取消IT商品', 10.00, 3, 7, 30.00)");
        jdbc.update("INSERT INTO pay_record (pay_no, order_no, user_id, channel, amount, status) "
                + "VALUES ('IT-PAY-CANCEL', 'IT-ORD-CANCEL', 999903, 'BALANCE', 30.00, 'SUCCESS')");

        // 两线程并发取消
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        List<String> errors = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<?> fa = pool.submit(() -> runCancel(orderCommandService, 999903L, "IT-ORD-CANCEL", go, wins, conflicts, errors));
        Future<?> fb = pool.submit(() -> runCancel(orderCommandService, 999903L, "IT-ORD-CANCEL", go, wins, conflicts, errors));
        go.countDown();
        fa.get(15, TimeUnit.SECONDS);
        fb.get(15, TimeUnit.SECONDS);
        pool.shutdownNow();

        // 断言：单赢家 + 明确冲突（落败方的异常消息随断言输出，便于诊断）
        assertThat(wins.get()).as("取消成功数；errors=%s", errors).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);

        // 终态：订单已取消；库存只回补一次（5 + 3 = 8，双回补会是 11）
        Integer status = jdbc.queryForObject(
                "SELECT status FROM order_main WHERE order_no = 'IT-ORD-CANCEL'", Integer.class);
        assertThat(status).isEqualTo(4);
        Integer stock = jdbc.queryForObject(
                "SELECT stock FROM catalog_product WHERE id = 990001", Integer.class);
        assertThat(stock).isEqualTo(8);

        // 钱包只加一次退款（0 + 30 = 30，双退款会是 60）
        BigDecimal wallet = jdbc.queryForObject(
                "SELECT balance FROM wallet WHERE user_id = 999903", BigDecimal.class);
        assertThat(wallet.compareTo(new BigDecimal("30.00"))).isEqualTo(0);
    }

    @Test
    void concurrentPayOfSameOrderChargesOnce() throws Exception {
        // 准备：待付款订单 + 余额充足的钱包（余额够扣两次，证明回滚是订单 CAS 触发的而不是余额不足）
        jdbc.update("INSERT INTO wallet (user_id, balance) VALUES (999904, 100.00)");
        jdbc.update("INSERT INTO order_main (order_no, user_id, status, total_amount, pay_amount) "
                + "VALUES ('IT-ORD-PAY', 999904, 0, 10.00, 10.00)");

        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<?> fa = pool.submit(() -> runPay(paymentService, 999904L, "IT-ORD-PAY", go, wins, conflicts));
        Future<?> fb = pool.submit(() -> runPay(paymentService, 999904L, "IT-ORD-PAY", go, wins, conflicts));
        go.countDown();
        fa.get(15, TimeUnit.SECONDS);
        fb.get(15, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);

        // 终态：订单已付款；钱包只扣一次（100 - 10 = 90，双扣会是 80）
        Integer status = jdbc.queryForObject(
                "SELECT status FROM order_main WHERE order_no = 'IT-ORD-PAY'", Integer.class);
        assertThat(status).isEqualTo(1);
        BigDecimal wallet = jdbc.queryForObject(
                "SELECT balance FROM wallet WHERE user_id = 999904", BigDecimal.class);
        assertThat(wallet.compareTo(new BigDecimal("90.00"))).isEqualTo(0);

        // SUCCESS 支付单只有一条（落败方的 PENDING 单随事务回滚消失）
        Integer successPays = jdbc.queryForObject(
                "SELECT COUNT(*) FROM pay_record WHERE order_no = 'IT-ORD-PAY' AND status = 'SUCCESS'",
                Integer.class);
        assertThat(successPays).isEqualTo(1);
    }

    private void runCancel(OrderCommandService service, Long userId, String orderNo,
                           CountDownLatch go, AtomicInteger wins, AtomicInteger conflicts, List<String> errors) {
        try {
            go.await(10, TimeUnit.SECONDS);
            service.cancel(userId, orderNo);
            wins.incrementAndGet();
        } catch (Exception e) {
            // 冲突（BizException）与死锁回滚（DataAccessException）都视为「未成功取消」；消息留痕供诊断
            errors.add(e.getClass().getSimpleName() + ":" + e.getMessage());
            conflicts.incrementAndGet();
        } catch (Error e) {
            errors.add(e.getClass().getSimpleName() + ":" + e.getMessage());
            conflicts.incrementAndGet();
        }
    }

    private void runPay(PaymentService service, Long userId, String orderNo,
                        CountDownLatch go, AtomicInteger wins, AtomicInteger conflicts) {
        try {
            go.await(10, TimeUnit.SECONDS);
            service.pay(userId, orderNo, null);
            wins.incrementAndGet();
        } catch (Exception e) {
            conflicts.incrementAndGet();
        } catch (Error e) {
            conflicts.incrementAndGet();
        }
    }
}
