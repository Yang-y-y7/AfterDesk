package com.afterdesk.modules.agent;

import com.afterdesk.modules.agent.adapter.mapper.ChatApprovalMapper;
import com.afterdesk.modules.agent.adapter.persistence.ChatApproval;
import com.afterdesk.modules.agent.api.ApprovalController;
import com.afterdesk.modules.agent.api.ApprovalResponse;
import com.afterdesk.modules.agent.application.ApprovalAssembler;
import com.afterdesk.modules.agent.application.approval.ApprovalService;
import com.afterdesk.modules.aftersale.application.TicketService;
import com.afterdesk.modules.conversation.application.ChatMessageService;
import com.afterdesk.modules.conversation.application.ChatSessionService;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.afterdesk.platform.api.Result;
import com.afterdesk.platform.security.LoginUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * agent 审批响应迁 api（票 10）：审批单实体映射逐字段对齐；
 * ApprovalService.findView 返回 ApprovalResponse；审批查询接口 Map 响应结构与键序不变。
 */
class ApprovalDtoMigrationTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void assemblerMapsApprovalEntityToResponse() {
        LocalDateTime expireAt = LocalDateTime.of(2026, 12, 22, 13, 0);
        ChatApproval approval = new ChatApproval();
        approval.setApprovalNo("AP-1");
        approval.setSessionId(2L);
        approval.setStatus("PENDING");
        approval.setToolName("submitAfterSaleRequest");
        approval.setToolArgs("{\"orderNo\":\"CP-1\"}");
        approval.setExpireAt(expireAt);

        ApprovalResponse response = ApprovalAssembler.approval(approval);

        assertThat(response.getApprovalNo()).isEqualTo("AP-1");
        assertThat(response.getSessionId()).isEqualTo(2L);
        assertThat(response.getStatus()).isEqualTo("PENDING");
        assertThat(response.getToolName()).isEqualTo("submitAfterSaleRequest");
        assertThat(response.getToolArgs()).isEqualTo("{\"orderNo\":\"CP-1\"}");
        assertThat(response.getExpireAt()).isEqualTo(expireAt);
    }

    @Test
    void serviceFindViewReturnsApprovalResponse() {
        ChatApprovalMapper mapper = Mockito.mock(ChatApprovalMapper.class);
        ApprovalService service = new ApprovalService(
                mapper,
                Mockito.mock(TicketService.class),
                new ObjectMapper(),
                Mockito.mock(PlatformTransactionManager.class));
        ChatApproval approval = new ChatApproval();
        approval.setApprovalNo("AP-2");
        approval.setSessionId(3L);
        approval.setStatus("PENDING");
        approval.setToolName("submitAfterSaleRequest");
        approval.setToolArgs("{}");
        when(mapper.selectOne(any())).thenReturn(approval);

        ApprovalResponse response = service.findView(100L, "AP-2");

        assertThat(response).isNotNull();
        assertThat(response.getApprovalNo()).isEqualTo("AP-2");
        assertThat(response.getSessionId()).isEqualTo(3L);
        assertThat(response.getStatus()).isEqualTo("PENDING");
    }

    @Test
    void controllerGetKeepsMapResponseShapeAndKeyOrder() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new LoginUser(100L, "zhangwei", "USER"), null, List.of()));
        ApprovalService approvalService = Mockito.mock(ApprovalService.class);
        ApprovalController controller = new ApprovalController(
                approvalService,
                Mockito.mock(ChatMessageService.class),
                Mockito.mock(ChatSessionService.class),
                Mockito.mock(FrameSinkPort.class));
        LocalDateTime expireAt = LocalDateTime.of(2026, 12, 22, 13, 0);
        when(approvalService.findView(100L, "AP-3")).thenReturn(ApprovalResponse.builder()
                .approvalNo("AP-3").sessionId(4L).status("PENDING")
                .toolName("submitAfterSaleRequest").toolArgs("{}").expireAt(expireAt).build());

        Result<Map<String, Object>> result = controller.get("AP-3");

        assertThat(result.getCode()).isZero();
        assertThat(result.getData()).containsOnlyKeys("approvalNo", "status", "toolName", "toolArgs", "expireAt");
        assertThat(result.getData().keySet()).containsExactly("approvalNo", "status", "toolName", "toolArgs", "expireAt");
        assertThat(result.getData().get("approvalNo")).isEqualTo("AP-3");
        assertThat(result.getData().get("expireAt")).isEqualTo(expireAt);
    }
}
