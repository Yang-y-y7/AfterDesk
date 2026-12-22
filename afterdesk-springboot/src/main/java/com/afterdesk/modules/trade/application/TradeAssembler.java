package com.afterdesk.modules.trade.application;

import com.afterdesk.modules.trade.adapter.persistence.Category;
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
import com.afterdesk.modules.trade.api.CategoryResponse;
import com.afterdesk.modules.trade.api.LogisticsTraceResponse;
import com.afterdesk.modules.trade.api.OrderItemResponse;
import com.afterdesk.modules.trade.api.OrderResponse;
import com.afterdesk.modules.trade.api.PayRecordResponse;
import com.afterdesk.modules.trade.api.ProductResponse;
import com.afterdesk.modules.trade.api.RefundRecordResponse;
import com.afterdesk.modules.trade.api.WalletLedgerResponse;
import com.afterdesk.modules.trade.api.WalletResponse;

/**
 * 交易域实体→响应装配（票 07a 基座 + 07b 扩展）：api 响应不持有持久化实体（R2），
 * 映射集中在本无状态工具类；只做单实体到单响应，不承担编排（订单详情由命令服务组装）。
 */
public final class TradeAssembler {

    private TradeAssembler() {
    }

    /**
     * 商品实体转响应，字段与原 ProductVO.of 逐一对齐（含逻辑删标记 deleted）。
     *
     * @param p 商品持久化实体
     * @return 商品响应
     */
    public static ProductResponse product(Product p) {
        return ProductResponse.builder()
                .id(p.getId())
                .categoryId(p.getCategoryId())
                .name(p.getName())
                .subtitle(p.getSubtitle())
                .description(p.getDescription())
                .coverUrl(p.getCoverUrl())
                .gallery(p.getGallery())
                .price(p.getPrice())
                .originalPrice(p.getOriginalPrice())
                .stock(p.getStock())
                .returnDays(p.getReturnDays())
                .status(p.getStatus())
                .deleted(p.getDeleted())
                .build();
    }

    /**
     * 分类实体转响应，字段与原 CategoryVO.of 逐一对齐（含逻辑删标记 deleted）。
     *
     * @param c 分类持久化实体
     * @return 分类响应
     */
    public static CategoryResponse category(Category c) {
        return CategoryResponse.builder()
                .id(c.getId())
                .name(c.getName())
                .parentId(c.getParentId())
                .sort(c.getSort())
                .deleted(c.getDeleted())
                .build();
    }

    /**
     * 订单主单实体转响应，字段与原 OrderVO.of 逐一对齐（含逻辑删标记 deleted）。
     *
     * @param o 订单主单持久化实体
     * @return 订单响应
     */
    public static OrderResponse order(OrderMain o) {
        return OrderResponse.builder()
                .id(o.getId())
                .orderNo(o.getOrderNo())
                .userId(o.getUserId())
                .totalAmount(o.getTotalAmount())
                .payAmount(o.getPayAmount())
                .status(o.getStatus())
                .receiverName(o.getReceiverName())
                .receiverPhone(o.getReceiverPhone())
                .receiverAddress(o.getReceiverAddress())
                .payTime(o.getPayTime())
                .shipTime(o.getShipTime())
                .receiveTime(o.getReceiveTime())
                .remark(o.getRemark())
                .deleted(o.getDeleted())
                .createdAt(o.getCreatedAt())
                .updatedAt(o.getUpdatedAt())
                .build();
    }

    /**
     * 支付单实体转响应，字段与原 PayRecordVO.of 逐一对齐。
     *
     * @param p 支付单持久化实体
     * @return 支付单响应
     */
    public static PayRecordResponse payRecord(PayRecord p) {
        PayRecordResponse r = new PayRecordResponse();
        r.setId(p.getId());
        r.setPayNo(p.getPayNo());
        r.setOrderNo(p.getOrderNo());
        r.setUserId(p.getUserId());
        r.setChannel(p.getChannel());
        r.setAmount(p.getAmount());
        r.setStatus(p.getStatus());
        r.setPaidAt(p.getPaidAt());
        r.setCreatedAt(p.getCreatedAt());
        r.setUpdatedAt(p.getUpdatedAt());
        return r;
    }

    /**
     * 退款单实体转响应，字段与原 RefundRecordVO.of 逐一对齐。
     *
     * @param r 退款单持久化实体
     * @return 退款单响应
     */
    public static RefundRecordResponse refundRecord(RefundRecord r) {
        RefundRecordResponse resp = new RefundRecordResponse();
        resp.setId(r.getId());
        resp.setRefundNo(r.getRefundNo());
        resp.setTicketNo(r.getTicketNo());
        resp.setOrderNo(r.getOrderNo());
        resp.setPayNo(r.getPayNo());
        resp.setUserId(r.getUserId());
        resp.setChannel(r.getChannel());
        resp.setAmount(r.getAmount());
        resp.setStatus(r.getStatus());
        resp.setRefundedAt(r.getRefundedAt());
        resp.setCreatedAt(r.getCreatedAt());
        resp.setUpdatedAt(r.getUpdatedAt());
        return resp;
    }

    /**
     * 收货地址实体转响应，字段与原 AddressVO.of 逐一对齐（含逻辑删标记 deleted）。
     *
     * @param a 地址持久化实体
     * @return 地址响应
     */
    public static AddressResponse address(MallAddress a) {
        AddressResponse r = new AddressResponse();
        r.setId(a.getId());
        r.setUserId(a.getUserId());
        r.setReceiverName(a.getReceiverName());
        r.setReceiverPhone(a.getReceiverPhone());
        r.setProvince(a.getProvince());
        r.setCity(a.getCity());
        r.setDistrict(a.getDistrict());
        r.setDetailAddress(a.getDetailAddress());
        r.setIsDefault(a.getIsDefault());
        r.setDeleted(a.getDeleted());
        r.setCreatedAt(a.getCreatedAt());
        r.setUpdatedAt(a.getUpdatedAt());
        return r;
    }

    /**
     * 钱包实体转响应，字段与原 WalletVO.of 逐一对齐。
     *
     * @param w 钱包持久化实体
     * @return 钱包响应
     */
    public static WalletResponse wallet(Wallet w) {
        WalletResponse r = new WalletResponse();
        r.setId(w.getId());
        r.setUserId(w.getUserId());
        r.setBalance(w.getBalance());
        r.setCreatedAt(w.getCreatedAt());
        r.setUpdatedAt(w.getUpdatedAt());
        return r;
    }

    /**
     * 钱包流水实体转响应，字段与原 WalletLedgerVO.of 逐一对齐。
     *
     * @param l 钱包流水持久化实体
     * @return 钱包流水响应
     */
    public static WalletLedgerResponse walletLedger(WalletLedger l) {
        WalletLedgerResponse r = new WalletLedgerResponse();
        r.setId(l.getId());
        r.setUserId(l.getUserId());
        r.setChangeType(l.getChangeType());
        r.setAmount(l.getAmount());
        r.setBalanceAfter(l.getBalanceAfter());
        r.setBizNo(l.getBizNo());
        r.setRemark(l.getRemark());
        r.setCreatedAt(l.getCreatedAt());
        return r;
    }

    /**
     * 订单明细实体转响应，字段对齐旧实体序列化结果，供订单详情组装。
     *
     * @param i 订单明细持久化实体
     * @return 订单明细响应
     */
    public static OrderItemResponse orderItem(OrderItem i) {
        return new OrderItemResponse(i.getId(), i.getOrderId(), i.getOrderNo(), i.getProductId(),
                i.getProductName(), i.getProductCover(), i.getUnitPrice(), i.getQuantity(),
                i.getReturnDays(), i.getAmount());
    }

    /**
     * 物流轨迹实体转响应，字段对齐旧实体序列化结果，供订单详情组装。
     *
     * @param t 物流轨迹持久化实体
     * @return 物流轨迹响应
     */
    public static LogisticsTraceResponse logisticsTrace(LogisticsTrace t) {
        return new LogisticsTraceResponse(t.getId(), t.getOrderNo(), t.getCarrier(), t.getTrackingNo(),
                t.getStatus(), t.getCurrentInfo(), t.getTraces(), t.getSignedTime(), t.getUpdatedAt());
    }
}
