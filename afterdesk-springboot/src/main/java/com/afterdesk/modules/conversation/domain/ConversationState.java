package com.afterdesk.modules.conversation.domain;

/**
 * 会话状态（PRD D15/D21）：与数据库 chat_session.status 的字符串一一对应，
 * 持久化用 {@link #name()}，不做数据迁移。
 */
public enum ConversationState {
    AI,
    WAITING,
    AGENT,
    CLOSED
}
