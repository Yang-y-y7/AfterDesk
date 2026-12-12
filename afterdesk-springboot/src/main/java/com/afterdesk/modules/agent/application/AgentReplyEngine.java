package com.afterdesk.modules.agent.application;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.afterdesk.modules.agent.adapter.mapper.AgentToolLogMapper;
import com.afterdesk.modules.agent.adapter.persistence.AgentToolLog;
import com.afterdesk.modules.agent.application.tools.OrderTools;
import com.afterdesk.modules.agent.application.tools.PolicyTools;
import com.afterdesk.modules.agent.application.tools.TicketTools;
import com.afterdesk.modules.agent.application.tools.TransferTools;
import com.afterdesk.chat.entity.ChatMessage;
import com.afterdesk.chat.reply.ReplyContext;
import com.afterdesk.chat.reply.ReplyEngine;
import com.afterdesk.chat.reply.ReplyResult;
import com.afterdesk.modules.agent.application.ToolRuntime;
import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import java.util.List;

/**
 * AI 回复主引擎：用 ReactAgent 跑「模型 → 调工具 → 再推理」的多轮循环，
 * 把增量文本通过 WebSocket 推给前端，最后返回完整答案与引用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "afterdesk.reply.engine", havingValue = "agent", matchIfMissing = true)
public class AgentReplyEngine implements ReplyEngine {

    private final ChatModel chatModel;
    private final OrderTools orderTools;
    private final TicketTools ticketTools;
    private final PolicyTools policyTools;
    private final TransferTools transferTools;
    private final AgentProperties properties;
    private final com.afterdesk.modules.agent.application.prompt.PromptRegistry promptRegistry;
    private final AgentToolLogMapper auditMapper;
    private final IntentClassifier intentClassifier;
    private final io.micrometer.core.instrument.MeterRegistry meterRegistry;

    private String instruction;

    @PostConstruct
    void loadPrompt() {
        var prompt = promptRegistry.get("aftersale-agent");
        this.instruction = prompt.content();
        log.info("agent prompt loaded: version={} updated={}", prompt.version(), prompt.updated());
    }

    @Override
    public ReplyResult reply(ReplyContext ctx) throws Exception {
        // 每轮构建 ToolRuntime（T5.1/D16）：显式上下文替代旧 AgentContext ThreadLocal；
        // 审计回填器挂回 ctx，编排层在 AI 答复落库后回填 message_id（T5.3）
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

        ReactAgent agent = ReactAgent.builder()
                .name("afterdesk_aftersale")
                .model(chatModel)
                .instruction(instruction)
                .methodTools(orderTools, ticketTools, policyTools, transferTools)
                .build();

        // shadow 意图分类（T8.1 / ticket #13a）：旁路观察不驱动路由；结果进日志与审计
        // （审计行 tool_name=intent_classifier，经 linker 串联本轮答复 message_id）。
        // 分类读消解后问题（ctx.getUserContent）；classify 自带兜底，失败不影响对话。
        if (properties.isClassifierShadow()) {
            long classifyStart = System.currentTimeMillis();
            IntentDecision decision = intentClassifier.classify(ctx.getUserContent());
            long classifyCost = System.currentTimeMillis() - classifyStart;
            log.info("intent shadow session={} intent={} confidence={} tier={} priority={} costMs={}",
                    ctx.getSessionId(), decision.intent(), decision.confidence(),
                    decision.intent().tier(), decision.intent().priority(), classifyCost);
            // D20：分类结果随 ToolRuntime 透传给转人工工具，reasonCode 由服务端映射（模型不再自由填）
            runtime.setIntentDecision(decision);
            runtime.recordIntentAudit(ctx.getUserContent(), decision, classifyCost);
        }

        String input = buildInput(ctx);
        log.debug("agent input: {}", input);
        long start = System.currentTimeMillis();
        io.micrometer.core.instrument.Timer.Sample sample =
                io.micrometer.core.instrument.Timer.start(meterRegistry);

        var answer = agent.call(input, RunnableConfig.builder()
                .threadId("s-" + ctx.getSessionId())
                .addMetadata("runtime", runtime)
                .build());

        String text = answer == null || answer.getText() == null ? "" : answer.getText();
        sample.stop(meterRegistry.timer("afterdesk.ai.reply", "engine", "agent"));

        if (com.afterdesk.chat.reply.LlmErrors.looksLikeError(text)) {
            log.warn("agent returned error text (session={}): {}", ctx.getSessionId(),
                    com.afterdesk.chat.reply.LlmErrors.abbreviate(text));
            text = com.afterdesk.chat.reply.LlmErrors.friendly(text);
            emitChunks(ctx.getSink(), text);
            return new ReplyResult(text, java.util.List.of());
        }
        log.info("agent answered in {} ms, {} chars", System.currentTimeMillis() - start, text.length());

        emitChunks(ctx.getSink(), text);
        return new ReplyResult(text, runtime.citations());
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