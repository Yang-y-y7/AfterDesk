package com.afterdesk.modules.conversation.domain;

/**
 * 消息角色（PRD D21 三层枚举之一）：chat_message.role 的字符串一一对应，
 * 持久化用 {@link #name()}。与 SysRole（USER/AGENT/ADMIN，identity 域）是两套语义。
 */
public enum MessageRole {
    USER,
    AI,
    AGENT,
    SYSTEM
}
