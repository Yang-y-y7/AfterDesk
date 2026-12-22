package com.afterdesk.modules.trade.api;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 退款单响应（票 07b）：api 层直接持有对外字段，字段名与 JSON 键保持原 RefundRecordVO 不变，
 * 纯数据不含持久化实体（R2）。
 */
@Data
public class RefundRecordResponse {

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
}
