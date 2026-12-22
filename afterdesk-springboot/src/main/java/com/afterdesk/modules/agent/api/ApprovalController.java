package com.afterdesk.modules.agent.api;

import com.afterdesk.modules.conversation.application.ChatMessageService;
import com.afterdesk.modules.conversation.application.ChatSessionService;
import com.afterdesk.modules.agent.api.ApprovalResponse;
import com.afterdesk.modules.agent.application.approval.ApprovalService;
import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.afterdesk.platform.api.Result;
import com.afterdesk.platform.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 审批接口（HITL）：AI 想执行退款/转人工这类写操作时，先落一条审批单等用户确认。
 */
@Tag(name = "人工审批")
@RestController
@RequestMapping("/api/chat/approvals")
@RequiredArgsConstructor
public class ApprovalController {

    private final ApprovalService approvalService;
    private final ChatMessageService messageService;
    private final ChatSessionService sessionService;
    private final FrameSinkPort frames;

    @Operation(summary = "确认执行（Human-in-the-loop）")
    @PostMapping("/{approvalNo}/approve")
    public Result<Map<String, Object>> approve(@PathVariable String approvalNo) {
        Long userId = SecurityUtils.userId();
        ApprovalResponse pending = approvalService.findView(userId, approvalNo);
        if (pending == null) {
            return Result.fail(com.afterdesk.platform.api.ResultCode.NOT_FOUND, "审批单不存在");
        }
        Map<String, Object> result = approvalService.approve(userId, approvalNo);

        String notice = "已创建售后工单 " + result.get("ticketNo") + "，我们会尽快处理。";
        messageService.append(pending.getSessionId(), "SYSTEM", notice, null, null, null, null);
        sessionService.touch(pending.getSessionId(), notice);

        frames.toUser(userId, ChatFrame.approvalResult(approvalNo, "APPROVED", notice, result));
        return Result.ok(result);
    }

    @Operation(summary = "取消申请")
    @PostMapping("/{approvalNo}/reject")
    public Result<Void> reject(@PathVariable String approvalNo) {
        Long userId = SecurityUtils.userId();
        ApprovalResponse pending = approvalService.findView(userId, approvalNo);
        approvalService.reject(userId, approvalNo);

        frames.toUser(userId, ChatFrame.approvalResult(approvalNo, "REJECTED", "已取消本次售后申请", null));
        if (pending != null) {
            messageService.append(pending.getSessionId(), "SYSTEM", "用户取消了本次售后申请", null, null, null, null);
        }
        return Result.ok();
    }

    @Operation(summary = "会话内待确认的审批单（刷新页面后用于恢复审批卡）")
    @GetMapping("/sessions/{sessionId}/pending")
    public Result<List<Map<String, Object>>> pendingBySession(@PathVariable Long sessionId) {
        return Result.ok(approvalService.pendingBySession(SecurityUtils.userId(), sessionId));
    }

    @Operation(summary = "查询审批单")
    @GetMapping("/{approvalNo}")
    public Result<Map<String, Object>> get(@PathVariable String approvalNo) {
        ApprovalResponse a = approvalService.findView(SecurityUtils.userId(), approvalNo);
        if (a == null) return Result.fail(com.afterdesk.platform.api.ResultCode.NOT_FOUND, "审批单不存在");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("approvalNo", a.getApprovalNo());
        m.put("status", a.getStatus());
        m.put("toolName", a.getToolName());
        m.put("toolArgs", a.getToolArgs());
        m.put("expireAt", a.getExpireAt());
        return Result.ok(m);
    }
}