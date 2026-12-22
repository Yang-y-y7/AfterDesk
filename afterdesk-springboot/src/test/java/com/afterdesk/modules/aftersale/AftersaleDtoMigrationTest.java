package com.afterdesk.modules.aftersale;

import com.afterdesk.modules.aftersale.adapter.persistence.AfterSaleTicket;
import com.afterdesk.modules.aftersale.adapter.persistence.AfterSaleTicketLog;
import com.afterdesk.modules.aftersale.api.TicketLogResponse;
import com.afterdesk.modules.aftersale.api.TicketResponse;
import com.afterdesk.modules.aftersale.application.AftersaleAssembler;
import com.afterdesk.modules.aftersale.application.TicketService;
import com.afterdesk.modules.conversation.api.WorkbenchController;
import com.afterdesk.modules.conversation.application.ChatMessageService;
import com.afterdesk.modules.conversation.application.ChatSessionService;
import com.afterdesk.modules.conversation.application.TransferService;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.afterdesk.modules.trade.adapter.persistence.RefundRecord;
import com.afterdesk.platform.api.PageResult;
import com.afterdesk.platform.api.Result;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * aftersale 响应迁 api 改名（票 08）：工单与工单日志实体映射逐字段对齐（含可空退款记录）；
 * 工作台工单列表与日志接口直接收发新响应类型。
 */
class AftersaleDtoMigrationTest {

    @Test
    void assemblerMapsTicketWithAndWithoutRefundRecord() {
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 22, 12, 0);
        LocalDateTime refundedAt = LocalDateTime.of(2026, 12, 22, 12, 5);
        AfterSaleTicket ticket = new AfterSaleTicket();
        ticket.setId(1L);
        ticket.setTicketNo("TK-1");
        ticket.setOrderNo("CP-1");
        ticket.setType("REFUND_RETURN");
        ticket.setReason("质量问题");
        ticket.setStatus("PENDING");
        ticket.setAmount(new BigDecimal("10.00"));
        ticket.setCreatedAt(createdAt);

        RefundRecord refund = new RefundRecord();
        refund.setRefundNo("RF-1");
        refund.setStatus("SUCCESS");
        refund.setChannel("BALANCE");
        refund.setAmount(new BigDecimal("10.00"));
        refund.setRefundedAt(refundedAt);

        TicketResponse withRefund = AftersaleAssembler.ticket(ticket, refund);

        assertThat(withRefund.getId()).isEqualTo(1L);
        assertThat(withRefund.getTicketNo()).isEqualTo("TK-1");
        assertThat(withRefund.getOrderNo()).isEqualTo("CP-1");
        assertThat(withRefund.getType()).isEqualTo("REFUND_RETURN");
        assertThat(withRefund.getReason()).isEqualTo("质量问题");
        assertThat(withRefund.getStatus()).isEqualTo("PENDING");
        assertThat(withRefund.getAmount()).isEqualByComparingTo("10.00");
        assertThat(withRefund.getCreatedAt()).isEqualTo(createdAt);
        assertThat(withRefund.getRefundNo()).isEqualTo("RF-1");
        assertThat(withRefund.getRefundStatus()).isEqualTo("SUCCESS");
        assertThat(withRefund.getRefundChannel()).isEqualTo("BALANCE");
        assertThat(withRefund.getRefundAmount()).isEqualByComparingTo("10.00");
        assertThat(withRefund.getRefundedAt()).isEqualTo(refundedAt);

        TicketResponse withoutRefund = AftersaleAssembler.ticket(ticket, null);

        assertThat(withoutRefund.getId()).isEqualTo(1L);
        assertThat(withoutRefund.getTicketNo()).isEqualTo("TK-1");
        assertThat(withoutRefund.getRefundNo()).isNull();
        assertThat(withoutRefund.getRefundStatus()).isNull();
        assertThat(withoutRefund.getRefundChannel()).isNull();
        assertThat(withoutRefund.getRefundAmount()).isNull();
        assertThat(withoutRefund.getRefundedAt()).isNull();
    }

    @Test
    void assemblerMapsTicketLogEntityToResponse() {
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 22, 12, 10);
        AfterSaleTicketLog log = new AfterSaleTicketLog();
        log.setId(9L);
        log.setTicketId(1L);
        log.setFromStatus("PENDING");
        log.setToStatus("APPROVED");
        log.setAction("APPROVE");
        log.setOperatorId(3L);
        log.setOperatorRole("AGENT");
        log.setRemark("同意退款");
        log.setCreatedAt(createdAt);

        TicketLogResponse response = AftersaleAssembler.ticketLog(log);

        assertThat(response.getId()).isEqualTo(9L);
        assertThat(response.getTicketId()).isEqualTo(1L);
        assertThat(response.getFromStatus()).isEqualTo("PENDING");
        assertThat(response.getToStatus()).isEqualTo("APPROVED");
        assertThat(response.getAction()).isEqualTo("APPROVE");
        assertThat(response.getOperatorId()).isEqualTo(3L);
        assertThat(response.getOperatorRole()).isEqualTo("AGENT");
        assertThat(response.getRemark()).isEqualTo("同意退款");
        assertThat(response.getCreatedAt()).isEqualTo(createdAt);
    }

    @Test
    void workbenchTicketEndpointsUseApiResponses() {
        TicketService ticketService = Mockito.mock(TicketService.class);
        WorkbenchController controller = new WorkbenchController(
                Mockito.mock(TransferService.class),
                ticketService,
                Mockito.mock(ChatMessageService.class),
                Mockito.mock(ChatSessionService.class),
                Mockito.mock(FrameSinkPort.class),
                new ObjectMapper());

        TicketResponse ticket = TicketResponse.builder()
                .id(1L).ticketNo("TK-1").orderNo("CP-1").status("PENDING").build();
        Page<TicketResponse> page = new Page<>(1, 20);
        page.setTotal(1);
        page.setRecords(List.of(ticket));
        when(ticketService.listWithRefund(null, 1, 20)).thenReturn(page);

        Result<PageResult<TicketResponse>> tickets = controller.tickets(null, 1, 20);

        assertThat(tickets.getCode()).isZero();
        assertThat(tickets.getData().total()).isEqualTo(1);
        assertThat(tickets.getData().records()).containsExactly(ticket);

        TicketLogResponse log = TicketLogResponse.builder()
                .id(9L).ticketId(1L).action("APPROVE").build();
        when(ticketService.logs(1L)).thenReturn(List.of(log));

        Result<List<TicketLogResponse>> logs = controller.logs(1L);

        assertThat(logs.getCode()).isZero();
        assertThat(logs.getData()).containsExactly(log);
    }
}
