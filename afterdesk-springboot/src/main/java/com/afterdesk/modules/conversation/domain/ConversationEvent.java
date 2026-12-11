package com.afterdesk.modules.conversation.domain;

/**
 * 驱动会话状态转移的业务事件（PRD D15/D17）：意图是 LLM 分类产物，驱动状态转移的是
 * 业务事件；「关闭」是单事件（SESSION_CLOSED），操作方（user|agent）由事件 payload 承载，
 * 不进 domain——两个 close 方法对任何状态都可达 CLOSED。
 */
public enum ConversationEvent {
    TRANSFER_REQUESTED,
    QUEUE_CANCELLED,
    AGENT_JOINED,
    USER_ENDED,
    SESSION_CLOSED,
    SESSION_REOPENED
}
