package com.afterdesk.modules.conversation.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * 出站帧统一具名 record（PRD D23 / ticket #06，T2.3）。
 *
 * <p>对照旧 {@code WsFrameType} 的 18 个帧常量一一对应（type 字面量即线上协议串，
 * 改动会同时破坏前端解析——ChatView.vue / AgentDesk.vue / ChatStream.vue）：
 * <pre>
 *   READY→Ready          ACK→Ack              AI_DELTA→AiDelta      AI_DONE→AiDone
 *   TOOL_CALL→ToolCall   APPROVAL→Approval    APPROVAL_RESULT→ApprovalResult
 *   QUEUE_STATUS→QueueStatus                  QUEUE_CANCELED→QueueCanceled
 *   AGENT_JOINED→AgentJoined                 AGENT_MESSAGE→AgentMessage
 *   SESSION_CLOSED→SessionClosed             SESSION_REOPENED→SessionReopened
 *   SESSION_SUMMARY→SessionSummary           QUEUE_CHANGED→QueueChanged
 *   AGENT_LEFT→AgentLeft PONG→Pong            ERROR→Error
 * </pre>
 *
 * <p>线格式与旧手拼 Map 完全一致：{@code {type, ts, ...具名字段}}，字段顺序 = record 组件顺序
 * （type、ts 在前）；可空字段标注 {@code NON_NULL}——值为 null 时整个键缺省，
 * 对应旧 Map「不 put null 键」的行为（键集合回归网见 ChatFrameSerializationTest）。
 * 业务代码一律经工厂方法构造，禁止再手拼 Map 帧（票面验收项）。
 *
 * <p>domain 层零框架：仅 Jackson 注解（序列化契约的一部分，非 Spring/MyBatis 依赖）。
 */
public sealed interface ChatFrame {

    String type();

    long ts();

    /** 握手完成：告知连接者自己的身份（登录后第一帧） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Ready(String type, long ts, Long userId, String role) implements ChatFrame {}

    /** 消息已接收（幂等去重后的确认，前端按 clientMsgId 对账） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Ack(String type, long ts, String clientMsgId, Long sessionId) implements ChatFrame {}

    /** AI 增量文本（伪流式按块回放） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record AiDelta(String type, long ts, String delta) implements ChatFrame {}

    /** 一轮回复完成：AI 消息落库后的终帧；degraded=true 表示降级文案 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record AiDone(String type, long ts, Long messageId, Long sessionId, String content,
                  List<Map<String, Object>> citations, Integer latencyMs, Boolean degraded)
            implements ChatFrame {}

    /** 工具调用可见化：running（带 args）/ done（带 costMs、截断 result）两种形状 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ToolCall(String type, long ts, String tool, String status, Map<String, Object> args,
                    Long costMs, String result) implements ChatFrame {}

    /** 写操作审批卡（HITL）：AI 想执行写操作时弹给用户确认 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Approval(String type, long ts, String approvalNo, String tool,
                    Map<String, Object> args, String expireAt) implements ChatFrame {}

    /** 审批结果：APPROVED（带 result）/ REJECTED（无 result） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ApprovalResult(String type, long ts, String approvalNo, String status,
                          String notice, Map<String, Object> result) implements ChatFrame {}

    /** 排队位置变化；priority 仅转人工入队时携带 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record QueueStatus(String type, long ts, int position, String reason, Integer priority)
            implements ChatFrame {}

    /** 用户取消排队成功 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record QueueCanceled(String type, long ts) implements ChatFrame {}

    /** 坐席接管成功（推给用户） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record AgentJoined(String type, long ts, Long agentId, String agentName) implements ChatFrame {}

    /** 人工消息转发：relay 形状（sessionId/from/userId）或坐席快回复形状（仅 content） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record AgentMessage(String type, long ts, Long sessionId, String from, String content, Long userId)
            implements ChatFrame {}

    /** 会话已结束（by = user | agent） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SessionClosed(String type, long ts, Long sessionId, String by) implements ChatFrame {}

    /** 已结束会话重开；用户消息触发的自动重开不带 sessionId（旧行为保留） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SessionReopened(String type, long ts, Long sessionId) implements ChatFrame {}

    /** 交接摘要就绪（异步生成后推给坐席） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SessionSummary(String type, long ts, Long sessionId, String summary) implements ChatFrame {}

    /** 排队队列变化（广播给全部在线连接，刷新工作台排队列表） */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record QueueChanged(String type, long ts, String at) implements ChatFrame {}

    /** 坐席离开（用户结束服务回 AI）；by 仅推给坐席侧携带 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record AgentLeft(String type, long ts, Long sessionId, String by) implements ChatFrame {}

    /** 心跳应答 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Pong(String type, long ts) implements ChatFrame {}

    /** 协议/服务错误帧 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Error(String type, long ts, int code, String message) implements ChatFrame {}

    // ---------- 工厂方法：type 串与 ts 在此钉死，业务侧不接触协议字面量 ----------

    public static Ready ready(Long userId, String role) {
        return new Ready("READY", System.currentTimeMillis(), userId, role);
    }

    public static Ack ack(String clientMsgId, Long sessionId) {
        return new Ack("ACK", System.currentTimeMillis(), clientMsgId, sessionId);
    }

    public static AiDelta aiDelta(String delta) {
        return new AiDelta("AI_DELTA", System.currentTimeMillis(), delta);
    }

    public static AiDone aiDone(Long messageId, Long sessionId, String content,
                                List<Map<String, Object>> citations, Integer latencyMs, Boolean degraded) {
        return new AiDone("AI_DONE", System.currentTimeMillis(), messageId, sessionId,
                content, citations, latencyMs, degraded);
    }

    public static ToolCall toolCallRunning(String tool, Map<String, Object> args) {
        return new ToolCall("TOOL_CALL", System.currentTimeMillis(), tool, "running", args, null, null);
    }

    public static ToolCall toolCallDone(String tool, Long costMs, String result) {
        return new ToolCall("TOOL_CALL", System.currentTimeMillis(), tool, "done", null, costMs, result);
    }

    public static Approval approval(String approvalNo, String tool, Map<String, Object> args, String expireAt) {
        return new Approval("APPROVAL", System.currentTimeMillis(), approvalNo, tool, args, expireAt);
    }

    public static ApprovalResult approvalResult(String approvalNo, String status,
                                                String notice, Map<String, Object> result) {
        return new ApprovalResult("APPROVAL_RESULT", System.currentTimeMillis(), approvalNo, status, notice, result);
    }

    public static QueueStatus queueStatus(int position, String reason, Integer priority) {
        return new QueueStatus("QUEUE_STATUS", System.currentTimeMillis(), position, reason, priority);
    }

    public static QueueCanceled queueCanceled() {
        return new QueueCanceled("QUEUE_CANCELED", System.currentTimeMillis());
    }

    public static AgentJoined agentJoined(Long agentId, String agentName) {
        return new AgentJoined("AGENT_JOINED", System.currentTimeMillis(), agentId, agentName);
    }

    /** 消息中转给坐席（带会话与来源） */
    public static AgentMessage agentMessage(Long sessionId, String from, String content, Long userId) {
        return new AgentMessage("AGENT_MESSAGE", System.currentTimeMillis(), sessionId, from, content, userId);
    }

    /** 坐席快回复推给用户（仅 content，旧行为保留） */
    public static AgentMessage agentMessage(String content) {
        return new AgentMessage("AGENT_MESSAGE", System.currentTimeMillis(), null, null, content, null);
    }

    public static SessionClosed sessionClosed(Long sessionId, String by) {
        return new SessionClosed("SESSION_CLOSED", System.currentTimeMillis(), sessionId, by);
    }

    /** 用户发消息触发的自动重开（不带 sessionId，旧行为保留） */
    public static SessionReopened sessionReopened() {
        return new SessionReopened("SESSION_REOPENED", System.currentTimeMillis(), null);
    }

    public static SessionReopened sessionReopened(Long sessionId) {
        return new SessionReopened("SESSION_REOPENED", System.currentTimeMillis(), sessionId);
    }

    public static SessionSummary sessionSummary(Long sessionId, String summary) {
        return new SessionSummary("SESSION_SUMMARY", System.currentTimeMillis(), sessionId, summary);
    }

    public static QueueChanged queueChanged(String at) {
        return new QueueChanged("QUEUE_CHANGED", System.currentTimeMillis(), at);
    }

    public static AgentLeft agentLeft(Long sessionId, String by) {
        return new AgentLeft("AGENT_LEFT", System.currentTimeMillis(), sessionId, by);
    }

    public static Pong pong() {
        return new Pong("PONG", System.currentTimeMillis());
    }

    public static Error error(int code, String message) {
        return new Error("ERROR", System.currentTimeMillis(), code, message);
    }
}
