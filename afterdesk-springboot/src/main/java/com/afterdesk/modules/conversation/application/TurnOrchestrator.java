package com.afterdesk.modules.conversation.application;

import com.afterdesk.modules.conversation.adapter.persistence.ChatMessage;
import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.ConversationState;
import com.afterdesk.modules.conversation.domain.MessageRole;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.afterdesk.modules.conversation.adapter.persistence.ChatSession;
import com.afterdesk.modules.conversation.application.reply.ReplyContext;
import com.afterdesk.modules.conversation.application.reply.ReplyEngine;
import com.afterdesk.modules.conversation.application.reply.ReplyResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.afterdesk.modules.conversation.application.TransferService;
import com.afterdesk.modules.conversation.application.ChatSessionService;
import com.afterdesk.modules.conversation.application.ChatMessageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 一轮对话的编排（PRD T2.4 / ticket #07）：WebSocket 收到 SEND 后的唯一入口。
 * 幂等落库 → ACK → 分流（人工 / 排队 / AI）→ ReplyEngine 流式回复 → 落库并推 AI_DONE。
 * 人工服务中不跑 AI，只把消息转给坐席；已结束的会话自动重开；模型异常翻成中文兜底文案。
 *
 * <p>自 ChatService 原样迁入（行为逐行保真）；WS Handler（api 层）直接调用本类。
 * #10 ToolRuntime 的每轮构建将在编排层接线（票面 D3：搬迁归本票，避免同一处代码改两遍）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnOrchestrator {

    private final ChatSessionService sessionService;
    private final ChatMessageService messageService;
    private final ReplyEngine replyEngine;
    private final ObjectMapper objectMapper;
    private final TransferService transferService;
    private final ConversationReferenceResolver referenceResolver;
    private final RollingSummaryService rollingSummaryService;
    /** 跨连接路由（toUser/broadcast）；本轮连接的帧经 sink 参数（轮次视图）发出 */
    private final FrameSinkPort frames;

    /** 处理一条用户消息：幂等去重、分流（AI / 排队 / 人工）、异常兜底 */
    public void handleSend(Long userId, Long sessionId, String clientMsgId, String content, FrameSinkPort sink) {

        org.slf4j.MDC.put(com.afterdesk.platform.trace.TraceIdFilter.MDC_KEY, "ws-" + sessionId);
        long start = System.currentTimeMillis();
        // 提到 try 外：降级路径也要能用 auditLinker 回填工具审计（T5.3）
        ReplyContext replyCtx = null;
        try {
            ChatSession session = sessionService.getOwned(userId, sessionId);
            // 已结束的会话再发消息：自动重开，历史不变，相当于「继续上次的对话」
            // （票 05b：reopen 返回 SessionVO 视图，此处无需回填实体——重开后确定回到 AI 态，后续分支行为不变）
            if (ConversationState.CLOSED.name().equals(session.getStatus())) {
                sessionService.reopen(userId, sessionId);
                sink.toSession(ChatFrame.sessionReopened());
            }

            // 幂等：前端重发同一条消息（clientMsgId 相同）时只落库一次
            ChatMessage existing = messageService.findUserMessage(sessionId, clientMsgId);
            if (existing == null) {
                messageService.append(sessionId, MessageRole.USER.name(), content, clientMsgId, null, null, null);
            }
            sessionService.touch(sessionId, content);

            // 人工服务中 AI 闭嘴：只把消息转发给坐席，不走大模型
            if (ConversationState.AGENT.name().equals(session.getStatus())) {
                sink.toSession(ChatFrame.ack(clientMsgId, sessionId));
                if (session.getAgentId() != null) {
                    frames.toUser(session.getAgentId(),
                            ChatFrame.agentMessage(sessionId, "USER", content, userId));
                }
                return;
            }

            // 排队中也不让 AI 接话，只回一个排队位置，避免用户以为已经在和机器人聊
            if (ConversationState.WAITING.name().equals(session.getStatus())) {
                sink.toSession(ChatFrame.ack(clientMsgId, sessionId));
                sink.toSession(ChatFrame.queueStatus(
                        transferService.queuePosition(session.getPriority(), sessionId),
                        session.getTransferReason(), null));
                return;
            }

            sink.toSession(ChatFrame.ack(clientMsgId, sessionId));

            // 上下文管线（T7）：摘要 + 滑窗 + 指代消解 + 两路分离。
            // 原文落库/审计不变（两路分离），模型输入替换为消解后问题（失败回退原文）
            List<ChatMessage> history = messageService.history(sessionId, 20);
            String rolling = rollingSummaryService.current(sessionId);
            String resolvedQuestion = referenceResolver.resolve(history, content);

            ReplyContext ctx = ReplyContext.builder()
                    .sessionId(sessionId)
                    .userId(userId)
                    .userContent(resolvedQuestion)
                    .history(history)
                    .sink(sink)
                    .rollingSummary(rolling)
                    .build();
            replyCtx = ctx;
            ReplyResult result = replyEngine.reply(ctx);

            String answer = result.text();
            String citationsJson = result.citations().isEmpty()
                    ? null : objectMapper.writeValueAsString(result.citations());
            ChatMessage ai = messageService.append(sessionId, MessageRole.AI.name(), answer, null, null, citationsJson,
                    result.promptKey());
            ai.setLatencyMs((int) (System.currentTimeMillis() - start));

            // 工具审计回填（T5.3）：AI 答复落库后把本轮工具调用行串上 message_id
            if (replyCtx.getAuditLinker() != null) {
                replyCtx.getAuditLinker().link(ai.getId());
            }

            sink.toSession(ChatFrame.aiDone(ai.getId(), sessionId, answer,
                    result.citations(), ai.getLatencyMs(), null));
            sessionService.touch(sessionId, answer);
            // 每轮结束异步生成滚动摘要（T7.1，不阻塞对话）
            rollingSummaryService.regenerateAsync(sessionId);
        } catch (Exception e) {
            log.error("handleSend failed session={}", sessionId, e);

            // 模型调用失败不要把原始异常抛给用户：翻成中文提示，并作为一条 AI 消息落库
            String friendly = com.afterdesk.modules.conversation.application.reply.LlmErrors.friendly(e);
            ChatMessage ai = null;
            try {
                ai = messageService.append(sessionId, MessageRole.AI.name(), friendly, null, null, null, null);
                sink.toSession(ChatFrame.aiDone(ai.getId(), sessionId, friendly,
                        java.util.List.of(), null, true));
            } catch (Exception inner) {
                log.error("failed to persist friendly error message", inner);
                sink.toSession(ChatFrame.error(50000, "AI 服务暂时不可用，请稍后重试或转人工"));
            } finally {
                // 降级路径同样回填审计（已执行的工具调用不能丢）；replyCtx 为 null 说明
                // 还没进回复引擎（缓冲必空）；ai 为 null 说明答复未落库，回填不到答复 id
                if (ai != null && replyCtx != null && replyCtx.getAuditLinker() != null) {
                    replyCtx.getAuditLinker().link(ai.getId());
                }
                // 降级轮也刷新滚动摘要（用户消息 + 兜底文案也是真实交换）
                rollingSummaryService.regenerateAsync(sessionId);
            }
        } finally {
            org.slf4j.MDC.remove(com.afterdesk.platform.trace.TraceIdFilter.MDC_KEY);
        }
    }
}
