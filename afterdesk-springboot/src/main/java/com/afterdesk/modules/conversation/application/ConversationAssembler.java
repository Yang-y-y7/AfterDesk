package com.afterdesk.modules.conversation.application;

import com.afterdesk.modules.conversation.adapter.persistence.ChatMessage;
import com.afterdesk.modules.conversation.adapter.persistence.ChatSession;
import com.afterdesk.modules.conversation.api.MessageResponse;
import com.afterdesk.modules.conversation.api.SessionResponse;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 会话实体→响应装配（票 09）：api 响应不持有持久化实体（R2），映射集中在本无状态工具类。
 * 消息的工具调用/引用以 JSON 文本落库，解析所需的 ObjectMapper 仍由调用方传入。
 */
public final class ConversationAssembler {

    private ConversationAssembler() {
    }

    /**
     * 消息实体转响应：toolCalls/citations 解析为 JSON 对象；空串转 null，非法 JSON 回退原字符串。
     *
     * @param m  消息持久化实体
     * @param om 调用方提供的 ObjectMapper
     * @return 消息响应
     */
    public static MessageResponse message(ChatMessage m, ObjectMapper om) {
        return MessageResponse.builder()
                .id(m.getId())
                .role(m.getRole())
                .content(m.getContent())
                .toolCalls(readJson(m.getToolCalls(), om))
                .citations(readJson(m.getCitations(), om))
                .clientMsgId(m.getClientMsgId())
                .latencyMs(m.getLatencyMs())
                .createdAt(m.getCreatedAt())
                .build();
    }

    /**
     * 会话实体转列表响应，字段与原 SessionVO.of 逐一对齐。
     *
     * @param s 会话持久化实体
     * @return 会话响应
     */
    public static SessionResponse session(ChatSession s) {
        return SessionResponse.builder()
                .id(s.getId())
                .sessionNo(s.getSessionNo())
                .status(s.getStatus())
                .lastMessage(s.getLastMessage())
                .lastMessageAt(s.getLastMessageAt())
                .unreadForAgent(s.getUnreadForAgent())
                .transferReason(s.getTransferReason())
                .priority(s.getPriority())
                .build();
    }

    private static Object readJson(String raw, ObjectMapper om) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return om.readValue(raw, Object.class);
        } catch (Exception e) {
            return raw;
        }
    }
}
