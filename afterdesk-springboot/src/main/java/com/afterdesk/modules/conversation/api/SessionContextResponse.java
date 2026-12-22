package com.afterdesk.modules.conversation.api;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 会话上下文响应（票 09）：保持 record 形态与嵌套 OrderBrief/TicketBrief record，
 * 字段名与 JSON 键保持原 SessionContextVO 不变。
 */
public record SessionContextResponse(
        SessionResponse session,
        List<OrderBrief> orders,
        List<TicketBrief> tickets,

        Integer queuePosition) {

    public record OrderBrief(String orderNo, int status, String statusName, BigDecimal amount,
                             String productName, LocalDateTime createdAt) {}

    public record TicketBrief(String ticketNo, String orderNo, String type, String status,
                              String statusLabel, LocalDateTime createdAt) {}
}
