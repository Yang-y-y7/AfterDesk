package com.afterdesk.modules.trade;

import com.afterdesk.modules.trade.adapter.mapper.CartItemMapper;
import com.afterdesk.modules.trade.adapter.mapper.LogisticsTraceMapper;
import com.afterdesk.modules.trade.adapter.mapper.OrderItemMapper;
import com.afterdesk.modules.trade.adapter.mapper.OrderMainMapper;
import com.afterdesk.modules.trade.adapter.mapper.ProductMapper;
import com.afterdesk.modules.trade.adapter.persistence.CartItem;
import com.afterdesk.modules.trade.adapter.persistence.LogisticsTrace;
import com.afterdesk.modules.trade.adapter.persistence.MallAddress;
import com.afterdesk.modules.trade.adapter.persistence.OrderItem;
import com.afterdesk.modules.trade.adapter.persistence.OrderMain;
import com.afterdesk.modules.trade.adapter.persistence.PayRecord;
import com.afterdesk.modules.trade.adapter.persistence.Product;
import com.afterdesk.modules.trade.adapter.persistence.RefundRecord;
import com.afterdesk.modules.trade.adapter.persistence.Wallet;
import com.afterdesk.modules.trade.adapter.persistence.WalletLedger;
import com.afterdesk.modules.trade.api.AddressResponse;
import com.afterdesk.modules.trade.api.CartLineResponse;
import com.afterdesk.modules.trade.api.LogisticsTraceResponse;
import com.afterdesk.modules.trade.api.OrderDetailResponse;
import com.afterdesk.modules.trade.api.OrderItemResponse;
import com.afterdesk.modules.trade.api.OrderResponse;
import com.afterdesk.modules.trade.api.PayRecordResponse;
import com.afterdesk.modules.trade.api.RefundRecordResponse;
import com.afterdesk.modules.trade.api.WalletLedgerResponse;
import com.afterdesk.modules.trade.api.WalletResponse;
import com.afterdesk.modules.trade.application.AddressService;
import com.afterdesk.modules.trade.application.CartService;
import com.afterdesk.modules.trade.application.OrderCommandService;
import com.afterdesk.modules.trade.application.OrderQueryService;
import com.afterdesk.modules.trade.application.PaymentService;
import com.afterdesk.modules.trade.application.ProductCache;
import com.afterdesk.modules.trade.application.TradeAssembler;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * trade 订单/支付/退款/钱包/地址/购物车 DTO 迁 api（票 07b）：
 * 实体映射逐字段对齐；订单详情输出纯响应并组装；购物车返回顶层 CartLineResponse。
 */
class TradeOrderDtoMigrationTest {

    private static final LocalDateTime T1 = LocalDateTime.of(2026, 12, 22, 10, 0);
    private static final LocalDateTime T2 = LocalDateTime.of(2026, 12, 22, 11, 0);

    @Test
    void assemblerMapsOrderEntityToResponse() {
        OrderMain o = new OrderMain();
        o.setId(1L);
        o.setOrderNo("CP-1");
        o.setUserId(2L);
        o.setTotalAmount(new BigDecimal("100.00"));
        o.setPayAmount(new BigDecimal("90.00"));
        o.setStatus(1);
        o.setReceiverName("张三");
        o.setReceiverPhone("13800000000");
        o.setReceiverAddress("江西省新余市");
        o.setPayTime(T1);
        o.setShipTime(T2);
        o.setReceiveTime(T2.plusHours(1));
        o.setRemark("尽快发货");
        o.setDeleted(0);
        o.setCreatedAt(T1);
        o.setUpdatedAt(T2);

        OrderResponse r = TradeAssembler.order(o);

        assertThat(r.getId()).isEqualTo(1L);
        assertThat(r.getOrderNo()).isEqualTo("CP-1");
        assertThat(r.getUserId()).isEqualTo(2L);
        assertThat(r.getTotalAmount()).isEqualByComparingTo("100.00");
        assertThat(r.getPayAmount()).isEqualByComparingTo("90.00");
        assertThat(r.getStatus()).isEqualTo(1);
        assertThat(r.getReceiverName()).isEqualTo("张三");
        assertThat(r.getReceiverPhone()).isEqualTo("13800000000");
        assertThat(r.getReceiverAddress()).isEqualTo("江西省新余市");
        assertThat(r.getPayTime()).isEqualTo(T1);
        assertThat(r.getShipTime()).isEqualTo(T2);
        assertThat(r.getReceiveTime()).isEqualTo(T2.plusHours(1));
        assertThat(r.getRemark()).isEqualTo("尽快发货");
        assertThat(r.getDeleted()).isZero();
        assertThat(r.getCreatedAt()).isEqualTo(T1);
        assertThat(r.getUpdatedAt()).isEqualTo(T2);
    }

    @Test
    void assemblerMapsPaymentRefundAddressWalletAndLedger() {
        PayRecord p = new PayRecord();
        p.setId(3L);
        p.setPayNo("PAY-1");
        p.setOrderNo("CP-1");
        p.setUserId(2L);
        p.setChannel("BALANCE");
        p.setAmount(new BigDecimal("90.00"));
        p.setStatus("SUCCESS");
        p.setPaidAt(T1);
        p.setCreatedAt(T1);
        p.setUpdatedAt(T2);
        PayRecordResponse pr = TradeAssembler.payRecord(p);
        assertThat(pr.getId()).isEqualTo(3L);
        assertThat(pr.getPayNo()).isEqualTo("PAY-1");
        assertThat(pr.getOrderNo()).isEqualTo("CP-1");
        assertThat(pr.getUserId()).isEqualTo(2L);
        assertThat(pr.getChannel()).isEqualTo("BALANCE");
        assertThat(pr.getAmount()).isEqualByComparingTo("90.00");
        assertThat(pr.getStatus()).isEqualTo("SUCCESS");
        assertThat(pr.getPaidAt()).isEqualTo(T1);
        assertThat(pr.getCreatedAt()).isEqualTo(T1);
        assertThat(pr.getUpdatedAt()).isEqualTo(T2);

        RefundRecord rr = new RefundRecord();
        rr.setId(4L);
        rr.setRefundNo("RF-1");
        rr.setTicketNo("TK-1");
        rr.setOrderNo("CP-1");
        rr.setPayNo("PAY-1");
        rr.setUserId(2L);
        rr.setChannel("BALANCE");
        rr.setAmount(new BigDecimal("90.00"));
        rr.setStatus("SUCCESS");
        rr.setRefundedAt(T2);
        rr.setCreatedAt(T1);
        rr.setUpdatedAt(T2);
        RefundRecordResponse rrr = TradeAssembler.refundRecord(rr);
        assertThat(rrr.getId()).isEqualTo(4L);
        assertThat(rrr.getRefundNo()).isEqualTo("RF-1");
        assertThat(rrr.getTicketNo()).isEqualTo("TK-1");
        assertThat(rrr.getOrderNo()).isEqualTo("CP-1");
        assertThat(rrr.getPayNo()).isEqualTo("PAY-1");
        assertThat(rrr.getUserId()).isEqualTo(2L);
        assertThat(rrr.getChannel()).isEqualTo("BALANCE");
        assertThat(rrr.getAmount()).isEqualByComparingTo("90.00");
        assertThat(rrr.getStatus()).isEqualTo("SUCCESS");
        assertThat(rrr.getRefundedAt()).isEqualTo(T2);
        assertThat(rrr.getCreatedAt()).isEqualTo(T1);
        assertThat(rrr.getUpdatedAt()).isEqualTo(T2);

        MallAddress a = new MallAddress();
        a.setId(5L);
        a.setUserId(2L);
        a.setReceiverName("张三");
        a.setReceiverPhone("13800000000");
        a.setProvince("江西省");
        a.setCity("新余市");
        a.setDistrict("渝水区");
        a.setDetailAddress("幸福路 1 号");
        a.setIsDefault(1);
        a.setDeleted(0);
        a.setCreatedAt(T1);
        a.setUpdatedAt(T2);
        AddressResponse ar = TradeAssembler.address(a);
        assertThat(ar.getId()).isEqualTo(5L);
        assertThat(ar.getUserId()).isEqualTo(2L);
        assertThat(ar.getReceiverName()).isEqualTo("张三");
        assertThat(ar.getReceiverPhone()).isEqualTo("13800000000");
        assertThat(ar.getProvince()).isEqualTo("江西省");
        assertThat(ar.getCity()).isEqualTo("新余市");
        assertThat(ar.getDistrict()).isEqualTo("渝水区");
        assertThat(ar.getDetailAddress()).isEqualTo("幸福路 1 号");
        assertThat(ar.getIsDefault()).isEqualTo(1);
        assertThat(ar.getDeleted()).isZero();
        assertThat(ar.getCreatedAt()).isEqualTo(T1);
        assertThat(ar.getUpdatedAt()).isEqualTo(T2);

        Wallet w = new Wallet();
        w.setId(6L);
        w.setUserId(2L);
        w.setBalance(new BigDecimal("50.00"));
        w.setCreatedAt(T1);
        w.setUpdatedAt(T2);
        WalletResponse wr = TradeAssembler.wallet(w);
        assertThat(wr.getId()).isEqualTo(6L);
        assertThat(wr.getUserId()).isEqualTo(2L);
        assertThat(wr.getBalance()).isEqualByComparingTo("50.00");
        assertThat(wr.getCreatedAt()).isEqualTo(T1);
        assertThat(wr.getUpdatedAt()).isEqualTo(T2);

        WalletLedger l = new WalletLedger();
        l.setId(7L);
        l.setUserId(2L);
        l.setChangeType("PAY");
        l.setAmount(new BigDecimal("-90.00"));
        l.setBalanceAfter(new BigDecimal("50.00"));
        l.setBizNo("PAY-1");
        l.setRemark("支付订单 CP-1");
        l.setCreatedAt(T2);
        WalletLedgerResponse lr = TradeAssembler.walletLedger(l);
        assertThat(lr.getId()).isEqualTo(7L);
        assertThat(lr.getUserId()).isEqualTo(2L);
        assertThat(lr.getChangeType()).isEqualTo("PAY");
        assertThat(lr.getAmount()).isEqualByComparingTo("-90.00");
        assertThat(lr.getBalanceAfter()).isEqualByComparingTo("50.00");
        assertThat(lr.getBizNo()).isEqualTo("PAY-1");
        assertThat(lr.getRemark()).isEqualTo("支付订单 CP-1");
        assertThat(lr.getCreatedAt()).isEqualTo(T2);
    }

    @Test
    void assemblerMapsOrderItemAndLogisticsTrace() {
        OrderItem item = new OrderItem();
        item.setId(8L);
        item.setOrderId(1L);
        item.setOrderNo("CP-1");
        item.setProductId(9L);
        item.setProductName("行李箱");
        item.setProductCover("https://oss/cover.png");
        item.setUnitPrice(new BigDecimal("90.00"));
        item.setQuantity(2);
        item.setReturnDays(7);
        item.setAmount(new BigDecimal("180.00"));
        OrderItemResponse ir = TradeAssembler.orderItem(item);
        assertThat(ir.id()).isEqualTo(8L);
        assertThat(ir.orderId()).isEqualTo(1L);
        assertThat(ir.orderNo()).isEqualTo("CP-1");
        assertThat(ir.productId()).isEqualTo(9L);
        assertThat(ir.productName()).isEqualTo("行李箱");
        assertThat(ir.productCover()).isEqualTo("https://oss/cover.png");
        assertThat(ir.unitPrice()).isEqualByComparingTo("90.00");
        assertThat(ir.quantity()).isEqualTo(2);
        assertThat(ir.returnDays()).isEqualTo(7);
        assertThat(ir.amount()).isEqualByComparingTo("180.00");

        LogisticsTrace t = new LogisticsTrace();
        t.setId(10L);
        t.setOrderNo("CP-1");
        t.setCarrier("顺丰速运");
        t.setTrackingNo("SF123");
        t.setStatus(2);
        t.setCurrentInfo("已签收");
        t.setTraces("[{\"time\":\"2026-12-22 11:00\"}]");
        t.setSignedTime(T2);
        t.setUpdatedAt(T2);
        LogisticsTraceResponse tr = TradeAssembler.logisticsTrace(t);
        assertThat(tr.id()).isEqualTo(10L);
        assertThat(tr.orderNo()).isEqualTo("CP-1");
        assertThat(tr.carrier()).isEqualTo("顺丰速运");
        assertThat(tr.trackingNo()).isEqualTo("SF123");
        assertThat(tr.status()).isEqualTo(2);
        assertThat(tr.currentInfo()).isEqualTo("已签收");
        assertThat(tr.traces()).isEqualTo("[{\"time\":\"2026-12-22 11:00\"}]");
        assertThat(tr.signedTime()).isEqualTo(T2);
        assertThat(tr.updatedAt()).isEqualTo(T2);
    }

    @Test
    void orderDetailAssemblesTopLevelResponsesWithoutPersistenceEntities() {
        OrderQueryService query = Mockito.mock(OrderQueryService.class);
        OrderCommandService service = new OrderCommandService(
                Mockito.mock(OrderMainMapper.class),
                Mockito.mock(PaymentService.class),
                Mockito.mock(OrderItemMapper.class),
                Mockito.mock(LogisticsTraceMapper.class),
                Mockito.mock(ProductMapper.class),
                Mockito.mock(CartService.class),
                Mockito.mock(AddressService.class),
                query,
                Mockito.mock(ProductCache.class));
        OrderResponse order = OrderResponse.builder()
                .id(1L).orderNo("CP-1").status(1).payAmount(new BigDecimal("90.00")).build();
        OrderItem item = new OrderItem();
        item.setId(8L);
        item.setProductName("行李箱");
        item.setQuantity(2);
        item.setAmount(new BigDecimal("180.00"));
        LogisticsTrace trace = new LogisticsTrace();
        trace.setId(10L);
        trace.setCarrier("顺丰速运");
        trace.setTrackingNo("SF123");
        when(query.findOwned(2L, "CP-1")).thenReturn(order);
        when(query.items(1L)).thenReturn(List.of(item));
        when(query.logistics("CP-1")).thenReturn(trace);
        when(query.statusName(1)).thenReturn("已支付");

        OrderDetailResponse detail = service.detail(2L, "CP-1");

        assertThat(detail.order()).isSameAs(order);
        assertThat(detail.items()).containsExactly(TradeAssembler.orderItem(item));
        assertThat(detail.logistics()).isEqualTo(TradeAssembler.logisticsTrace(trace));
        assertThat(detail.statusName()).isEqualTo("已支付");
    }

    @Test
    void cartServiceReturnsTopLevelCartLineResponses() {
        CartItemMapper cartMapper = Mockito.mock(CartItemMapper.class);
        ProductMapper productMapper = Mockito.mock(ProductMapper.class);
        CartService cartService = new CartService(cartMapper, productMapper);
        CartItem ci = new CartItem();
        ci.setId(11L);
        ci.setUserId(2L);
        ci.setProductId(9L);
        ci.setQuantity(2);
        ci.setSelected(1);
        ci.setUpdatedAt(T1);
        Product p = new Product();
        p.setId(9L);
        p.setName("行李箱");
        p.setSubtitle("20寸");
        p.setPrice(new BigDecimal("90.00"));
        p.setStock(5);
        p.setReturnDays(7);
        when(cartMapper.selectList(any())).thenReturn(List.of(ci));
        when(productMapper.selectBatchIds(Mockito.anyCollection())).thenReturn(List.of(p));

        List<CartLineResponse> lines = cartService.list(2L);

        assertThat(lines).hasSize(1);
        CartLineResponse line = lines.get(0);
        assertThat(line.id()).isEqualTo(11L);
        assertThat(line.productId()).isEqualTo(9L);
        assertThat(line.name()).isEqualTo("行李箱");
        assertThat(line.subtitle()).isEqualTo("20寸");
        assertThat(line.price()).isEqualByComparingTo("90.00");
        assertThat(line.stock()).isEqualTo(5);
        assertThat(line.quantity()).isEqualTo(2);
        assertThat(line.selected()).isTrue();
        assertThat(line.amount()).isEqualByComparingTo("180.00");
        assertThat(line.returnDays()).isEqualTo(7);
    }
}
