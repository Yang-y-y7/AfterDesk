package com.afterdesk.modules.agent.application;

import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.alibaba.cloud.ai.graph.agent.tools.ToolContextHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 单轮对话的工具执行上下文（PRD T5.1 / ticket #10，D16）：由 AgentReplyEngine 每轮构建，
 * 经 {@code RunnableConfig.addMetadata("runtime", this)} 挂载 → 框架透传 →
 * 工具方法以 ToolContext 参数经 {@link #from} 取回。显式替代旧 AgentContext ThreadLocal
 * （clear 零调用的泄漏隐患随之消灭）。
 *
 * <p>携带：用户/会话标识、本轮出站视图（FrameSinkPort，D23）、引用收集器（按引用传递的
 * 可变列表，天然线程安全）、traceId（MDC 现场捕获）、工具审计缓冲（T5.3：行数据在调用时
 * 定型，message_id 在 AI 答复落库后由审计回填器补齐写入——工具调用先于答复存在，这是
 * 串联两者的唯一时序合法路径）。
 */
@Slf4j
public final class ToolRuntime {

    /** 单次工具调用的定型审计行；messageId 由审计回填器在落库后补齐 */
    public record PendingToolAudit(String toolName, String argumentsJson, String resultJson,
                                   boolean success, int costMs, String traceId) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Long userId;
    private final Long sessionId;
    private final FrameSinkPort sink;
    private final String traceId;
    private final List<Map<String, Object>> citations = new ArrayList<>();
    private final List<PendingToolAudit> auditBuffer = new ArrayList<>();
    /** 本轮 shadow 分类决策（13a：供转人工工具映射 reasonCode；shadow 关闭时为 null） */
    private IntentDecision intentDecision;

    private ToolRuntime(Long userId, Long sessionId, FrameSinkPort sink, String traceId) {
        this.userId = userId;
        this.sessionId = sessionId;
        this.sink = sink;
        this.traceId = traceId;
    }

    public static ToolRuntime of(Long userId, Long sessionId, FrameSinkPort sink) {
        String traceId = org.slf4j.MDC.get(com.afterdesk.common.trace.TraceIdFilter.MDC_KEY);
        return new ToolRuntime(userId, sessionId, sink, traceId);
    }

    /** 工具方法入口：从框架透传的 ToolContext 取回本轮 runtime（D16 唯一合法通道） */
    public static ToolRuntime from(ToolContext context) {
        ToolRuntime runtime = ToolContextHelper.getMetadataOrDefault(context, "runtime", ToolRuntime.class, null);
        if (runtime == null) {
            throw new IllegalStateException(
                    "ToolContext 中缺少 runtime（工具只能在携带 ToolRuntime 的 agent 轮次内调用）");
        }
        return runtime;
    }

    public Long userId() { return userId; }

    public Long sessionId() { return sessionId; }

    /** 本轮出站视图；无前端连接的轮次为 null（工具侧判空跳帧） */
    public FrameSinkPort sink() { return sink; }

    public List<PendingToolAudit> auditBuffer() { return List.copyOf(auditBuffer); }

    /** 本轮意图决策（可能为 null：shadow 关闭或分类失败前） */
    public IntentDecision intentDecision() { return intentDecision; }

    public void setIntentDecision(IntentDecision intentDecision) { this.intentDecision = intentDecision; }

    /**
     * 工具执行包装（原 ToolTracer 语义逐行保真）：TOOL_CALL 帧推给前端、审计行进入缓冲、
     * 技术异常翻成中文提示。sink 为 null（如无前端连接的轮次）时静默跳过帧发送。
     */
    public String trace(String tool, Map<String, Object> args, Supplier<String> body) {
        long start = System.currentTimeMillis();
        String argsJson = writeJson(args);
        if (sink != null) {
            sink.toSession(ChatFrame.toolCallRunning(tool, args));
        }
        String result;
        boolean success = true;
        try {
            result = body.get();
        } catch (Exception e) {
            success = false;
            // 技术异常（SQL、网络）不要把原文甩给用户，日志里留全量堆栈
            log.error("tool {} failed", tool, e);
            result = e instanceof com.afterdesk.common.exception.BizException
                    ? "工具执行失败：" + e.getMessage()
                    : "工具暂时执行失败，请稍后重试；如果一直失败，可以转人工处理";
        }
        int costMs = (int) (System.currentTimeMillis() - start);
        auditBuffer.add(new PendingToolAudit(tool, argsJson, writeJson(result), success, costMs, traceId));
        if (sink != null) {
            String brief = result.length() > 300 ? result.substring(0, 300) + "…" : result;
            sink.toSession(ChatFrame.toolCallDone(tool, (long) costMs, brief));
        }
        return result;
    }

    /** 引用收集（原 AgentContext.addCitation 语义保真），前端来源卡片用 */
    public void addCitation(int index, String docTitle, String titlePath, String snippet, double score) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("index", index);
        m.put("docTitle", docTitle);
        m.put("titlePath", titlePath);
        m.put("snippet", snippet);
        m.put("score", Math.round(score * 1000) / 1000.0);
        citations.add(m);
    }

    /**
     * shadow 意图分类的审计行（ticket #13a / T8.1）：tool_name=intent_classifier，
     * 与工具审计同一缓冲、同一回填链路（message_id 串联到本轮答复）。
     * arguments 记录分类实际读取的文本（消解后问题）。
     */
    public void recordIntentAudit(String classifiedQuestion, IntentDecision decision, long costMs) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("intent", decision.intent().name());
        result.put("confidence", decision.confidence());
        result.put("tier", decision.intent().tier().name());
        result.put("priority", decision.intent().priority());
        result.put("reasonCode", decision.intent().reasonCode());
        auditBuffer.add(new PendingToolAudit(
                "intent_classifier", writeJson(classifiedQuestion), writeJson(result), true, (int) costMs, traceId));
    }

    /**
     * 通用审计行（ticket #13b：脚本档关键词逃生阀直调转人工也留痕），
     * 与工具审计同一缓冲、同一 message_id 回填链路。
     */
    public void recordAudit(String toolName, Map<String, Object> args, Map<String, Object> result,
                            boolean success, int costMs) {
        auditBuffer.add(new PendingToolAudit(toolName, writeJson(args), writeJson(result), success, costMs, traceId));
    }

    /** 本轮引用快照（答复落库与 AI_DONE 帧使用） */
    public List<Map<String, Object>> citations() {
        return List.copyOf(citations);
    }

    private static String writeJson(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            return "null";
        }
    }
}
