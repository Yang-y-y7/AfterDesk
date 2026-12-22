package com.afterdesk.modules.aftersale.api;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 工单响应（票 08）：字段名与 JSON 键保持原 TicketVO 不变，纯数据不含持久化实体。
 */
@Data
@Builder
public class TicketResponse {
    private Long id;
    private String ticketNo;
    private String orderNo;
    private String type;
    private String reason;
    private String status;
    private BigDecimal amount;
    private LocalDateTime createdAt;

    private String refundNo;

    private String refundStatus;
    private String refundChannel;
    private BigDecimal refundAmount;
    private LocalDateTime refundedAt;
}
