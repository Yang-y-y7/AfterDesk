package com.afterdesk.modules.conversation;

import com.afterdesk.modules.conversation.adapter.persistence.ChatMessage;
import com.afterdesk.modules.conversation.adapter.persistence.ChatSession;
import com.afterdesk.modules.conversation.api.MessageResponse;
import com.afterdesk.modules.conversation.api.SessionContextResponse;
import com.afterdesk.modules.conversation.api.SessionResponse;
import com.afterdesk.modules.conversation.application.ConversationAssembler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * conversation 响应迁 api 改名（票 09）：消息（含工具调用/引用 JSON）、会话实体映射逐字段对齐；
 * SessionContextResponse 保留嵌套 OrderBrief/TicketBrief record。
 */
class ConversationDtoMigrationTest {

    @Test
    void assemblerMapsMessageAndParsesJsonFields() {
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 22, 12, 0);
        ChatMessage message = new ChatMessage();
        message.setId(1L);
        message.setRole("AI");
        message.setContent("已为您查询订单");
        message.setToolCalls("{\"name\":\"OrderTools\",\"args\":{\"orderNo\":\"CP-1\"}}");
        message.setCitations("[\"退换货政策\"]");
        message.setClientMsgId("client-1");
        message.setLatencyMs(120);
        message.setCreatedAt(createdAt);

        MessageResponse response = ConversationAssembler.message(message, new ObjectMapper());

        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getRole()).isEqualTo("AI");
        assertThat(response.getContent()).isEqualTo("已为您查询订单");
        assertThat(response.getToolCalls()).isInstanceOf(java.util.Map.class);
        assertThat(((java.util.Map<?, ?>) response.getToolCalls()).get("name")).isEqualTo("OrderTools");
        assertThat(response.getCitations()).isEqualTo(List.of("退换货政策"));
        assertThat(response.getClientMsgId()).isEqualTo("client-1");
        assertThat(response.getLatencyMs()).isEqualTo(120);
        assertThat(response.getCreatedAt()).isEqualTo(createdAt);
    }

    @Test
    void assemblerFallsBackToRawStringWhenMessageJsonInvalid() {
        ChatMessage message = new ChatMessage();
        message.setId(2L);
        message.setRole("AI");
        message.setContent("空工具调用");
        message.setToolCalls("not-json");
        message.setCitations("  ");

        MessageResponse response = ConversationAssembler.message(message, new ObjectMapper());

        assertThat(response.getToolCalls()).isEqualTo("not-json");
        assertThat(response.getCitations()).isNull();
    }

    @Test
    void assemblerMapsSessionEntityToResponse() {
        LocalDateTime lastMessageAt = LocalDateTime.of(2026, 12, 22, 11, 30);
        ChatSession session = new ChatSession();
        session.setId(3L);
        session.setSessionNo("S-3");
        session.setStatus("WAITING");
        session.setLastMessage("我要转人工");
        session.setLastMessageAt(lastMessageAt);
        session.setUnreadForAgent(2);
        session.setTransferReason("用户要求人工");
        session.setPriority(90);

        SessionResponse response = ConversationAssembler.session(session);

        assertThat(response.getId()).isEqualTo(3L);
        assertThat(response.getSessionNo()).isEqualTo("S-3");
        assertThat(response.getStatus()).isEqualTo("WAITING");
        assertThat(response.getLastMessage()).isEqualTo("我要转人工");
        assertThat(response.getLastMessageAt()).isEqualTo(lastMessageAt);
        assertThat(response.getUnreadForAgent()).isEqualTo(2);
        assertThat(response.getTransferReason()).isEqualTo("用户要求人工");
        assertThat(response.getPriority()).isEqualTo(90);
    }

    @Test
    void sessionContextResponseKeepsNestedBriefRecords() {
        SessionResponse session = SessionResponse.builder().id(3L).sessionNo("S-3").status("AI").build();
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 22, 9, 0);
        SessionContextResponse.OrderBrief order = new SessionContextResponse.OrderBrief(
                "CP-1", 2, "已发货", new BigDecimal("99.00"), "行李箱", createdAt);
        SessionContextResponse.TicketBrief ticket = new SessionContextResponse.TicketBrief(
                "TK-1", "CP-1", "REFUND_RETURN", "PENDING", "待审核", createdAt);

        SessionContextResponse context = new SessionContextResponse(session, List.of(order), List.of(ticket), 1);

        assertThat(context.session()).isSameAs(session);
        assertThat(context.orders()).containsExactly(order);
        assertThat(context.tickets()).containsExactly(ticket);
        assertThat(context.queuePosition()).isEqualTo(1);
        assertThat(order.orderNo()).isEqualTo("CP-1");
        assertThat(order.statusName()).isEqualTo("已发货");
        assertThat(order.productName()).isEqualTo("行李箱");
        assertThat(ticket.ticketNo()).isEqualTo("TK-1");
        assertThat(ticket.statusLabel()).isEqualTo("待审核");
    }
}
