package com.afterdesk.modules.conversation.application.reply;

/**
 * 工具审计回填器（ticket #10 / T5.3）：AI 答复消息落库后由编排层调用，
 * 把本轮缓冲的工具审计行写库并串上答复 message_id。
 *
 * <p>时序事实：工具调用发生在 AI 答复存在之前，审计行只能在调用时定型、
 * 落库后回填——这是 agent_tool_log.message_id 串联「工具调用 ↔ 具体答复」的
 * 唯一时序合法路径。接口由 conversation 侧定义、agent 侧实现（D23 单向合法）。
 */
@FunctionalInterface
public interface ToolAuditLinker {

    void link(Long messageId);
}
