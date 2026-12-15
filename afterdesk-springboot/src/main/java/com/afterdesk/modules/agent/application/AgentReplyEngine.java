package com.afterdesk.modules.agent.application;

import com.afterdesk.modules.agent.adapter.mapper.AgentToolLogMapper;
import com.afterdesk.modules.agent.adapter.persistence.AgentToolLog;
import com.afterdesk.modules.agent.application.routing.ConversationGraph;
import com.afterdesk.modules.agent.application.routing.ExpertAgents;
import com.afterdesk.modules.conversation.adapter.persistence.ChatMessage;
import com.afterdesk.modules.conversation.application.reply.ReplyContext;
import com.afterdesk.modules.conversation.application.reply.ReplyEngine;
import com.afterdesk.modules.conversation.application.reply.ReplyResult;
import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.alibaba.cloud.ai.graph.OverAllState;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * AI 回复主引擎（ticket #13b 图路由版）：一次 reply = 分类（classify_intent）→ 五档分发 →
 * 业务/退款/知识/转人工四专家子图 或 零模型脚本档 → 答复文本流式下发。
 *
 * <p>13a 的 shadow 分类旁路已按票面顺序移除——分类现在是路由的正式入口，单轮恰好一次
 * 分类调用（意图审计行可核对）。引擎只负责编排输入输出（ToolRuntime 构建、审计回填、
 * 错误文案、分片推帧），路由与专家装配在 {@link ConversationGraph}/{@code ExpertAgents}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "afterdesk.reply.engine", havingValue = "agent", matchIfMissing = true)
public class AgentReplyEngine implements ReplyEngine {

    private final ConversationGraph graph;
    private final ExpertAgents experts;
    private final AgentProperties properties;
    private final AgentToolLogMapper auditMapper;
    private final io.micrometer.core.instrument.MeterRegistry meterRegistry;

    @Override
    public ReplyResult reply(ReplyContext ctx) throws Exception {
        // 每轮构建 ToolRuntime（T5.1/D16）：显式上下文替代旧 AgentContext ThreadLocal；
        // 审计回填器挂回 ctx，编排层在 AI 答复落库后回填 message_id（T5.3）。
        // runtime 经 RunnableConfig.metadata 进入图节点与子图工具（同一通道，#10 语义不变）
        ToolRuntime runtime = ToolRuntime.of(ctx.getUserId(), ctx.getSessionId(), ctx.getSink());
        ctx.setAuditLinker(messageId -> {
            try {
                for (ToolRuntime.PendingToolAudit p : runtime.auditBuffer()) {
                    AgentToolLog row = new AgentToolLog();
                    row.setSessionId(runtime.sessionId());
                    row.setMessageId(messageId);
                    row.setToolName(p.toolName());
                    row.setArguments(p.argumentsJson());
                    row.setResult(p.resultJson());
                    row.setSuccess(p.success());
                    row.setCostMs(p.costMs());
                    row.setTraceId(p.traceId());
                    auditMapper.insert(row);
                }
            } catch (Exception e) {
                // 审计落库失败不影响对话主流程，但必须留痕可查
                log.error("tool audit flush failed session={}: {}", ctx.getSessionId(), e.getMessage());
            }
        });

        String input = buildInput(ctx);
        log.debug("agent input: {}", input);
        long start = System.currentTimeMillis();
        io.micrometer.core.instrument.Timer.Sample sample =
                io.micrometer.core.instrument.Timer.start(meterRegistry);

        Optional<OverAllState> result = graph.invoke(ctx.getUserContent(), input, runtime);
        sample.stop(meterRegistry.timer("afterdesk.ai.reply", "engine", "agent"));

        String text = graph.extractReply(result);
        if (com.afterdesk.modules.conversation.application.reply.LlmErrors.looksLikeError(text)) {
            log.warn("agent returned error text (session={}): {}", ctx.getSessionId(),
                    com.afterdesk.modules.conversation.application.reply.LlmErrors.abbreviate(text));
            text = com.afterdesk.modules.conversation.application.reply.LlmErrors.friendly(text);
            emitChunks(ctx.getSink(), text);
            // 兜底文案是代码生成而非提示词产物，promptKey 落 null（prompt_version 不冒用专家版本）
            return new ReplyResult(text, List.of(), null);
        }
        log.info("agent answered in {} ms, {} chars", System.currentTimeMillis() - start, text.length());

        emitChunks(ctx.getSink(), text);
        // prompt_version 语义修正：按本轮路由档位取实际命中的专家提示词 key；
        // 脚本档/分类缺失为 null，落库侧不再固定记录主提示词版本
        AgentTier tier = runtime.intentDecision() == null
                ? null : runtime.intentDecision().intent().tier();
        return new ReplyResult(text, runtime.citations(), tier == null ? null : experts.promptKey(tier));
    }

    private void emitChunks(FrameSinkPort sink, String text) {
        if (text == null || text.isEmpty()) return;
        int size = Math.max(4, properties.getChunkSize());
        for (int i = 0; i < text.length(); i += size) {
            sink.toSession(ChatFrame.aiDelta(text.substring(i, Math.min(text.length(), i + size))));
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private String buildInput(ReplyContext ctx) {
        List<ChatMessage> history = ctx.getHistory();
        StringBuilder sb = new StringBuilder();
        // 「此前进展」背景（T7.1 滚动摘要，覆盖滑窗之外的更早上下文；帮助模型理解指代）
        if (ctx.getRollingSummary() != null && !ctx.getRollingSummary().isBlank()) {
            sb.append("【此前进展】\n").append(ctx.getRollingSummary()).append("\n\n");
        }
        if (history != null && history.size() > 1) {
            sb.append("【最近对话】\n");
            history.stream()
                    .filter(m -> !"AI".equals(m.getRole()) || m.getContent() != null)
                    .skip(Math.max(0, history.size() - 9L))
                    .forEach(m -> sb.append(switch (m.getRole()) {
                        case "USER" -> "用户：";
                        case "AI" -> "客服：";
                        default -> "系统：";
                    }).append(truncate(m.getContent(), 300)).append("\n"));
        }
        sb.append("【用户最新消息】\n").append(ctx.getUserContent());
        return sb.toString();
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
