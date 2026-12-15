package com.afterdesk.modules.trade.application;

import com.afterdesk.modules.trade.adapter.persistence.RefundRecord;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 退款单对外视图（D12）：api 层经它读取退款单字段，不触碰 adapter 持久化实体（R2）。
 * 字段与 {@link RefundRecord} 逐一对齐，保证迁移前后接口 JSON 逐字段一致；
 * 实体归属 trade（第二写入方是支付侧取消退款），本 VO 供售后工单列表复用。
 */
@Data
public class RefundRecordVO {

    private Long id;
    private String refundNo;
    private String ticketNo;
    private String orderNo;
    private String payNo;
    private Long userId;
    private String channel;
    private BigDecimal amount;
    private String status;
    private LocalDateTime refundedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 实体 → 视图映射 */
    public static RefundRecordVO of(RefundRecord r) {
        RefundRecordVO vo = new RefundRecordVO();
        vo.setId(r.getId());
        vo.setRefundNo(r.getRefundNo());
        vo.setTicketNo(r.getTicketNo());
        vo.setOrderNo(r.getOrderNo());
        vo.setPayNo(r.getPayNo());
        vo.setUserId(r.getUserId());
        vo.setChannel(r.getChannel());
        vo.setAmount(r.getAmount());
        vo.setStatus(r.getStatus());
        vo.setRefundedAt(r.getRefundedAt());
        vo.setCreatedAt(r.getCreatedAt());
        vo.setUpdatedAt(r.getUpdatedAt());
        return vo;
    }
}
