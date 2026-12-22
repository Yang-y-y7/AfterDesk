package com.afterdesk.modules.conversation.application;
import com.afterdesk.modules.conversation.domain.MessageRole;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.afterdesk.modules.conversation.adapter.persistence.ChatMessage;
import com.afterdesk.modules.conversation.adapter.mapper.ChatMessageMapper;
import com.afterdesk.modules.conversation.api.MessageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 会话消息读写。用户消息按 clientMsgId 做幂等，重发不会产生重复记录。
 */
@Service
@RequiredArgsConstructor
public class ChatMessageService {

    private final ChatMessageMapper messageMapper;
    private final com.afterdesk.platform.prompt.PromptRegistry promptRegistry;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    /**
     * 追加一条消息，返回落库后的实体。
     *
     * @param promptKey AI 答复实际使用的提示词 key（按路由档位取自 ExpertAgents.promptKey），
     *                  落库时经 PromptRegistry 换成版本号；脚本档/兜底文案/非 AI 角色传 null，
     *                  prompt_version 落 NULL——不再固定记录主提示词版本（语义修正）
     */
    public ChatMessage append(Long sessionId, String role, String content,
                              String clientMsgId, String toolCalls, String citations, String promptKey) {
        ChatMessage m = new ChatMessage();
        m.setSessionId(sessionId);
        m.setRole(role);
        m.setContent(content);
        m.setClientMsgId(clientMsgId);
        m.setToolCalls(toolCalls);
        m.setCitations(citations);
        if (MessageRole.AI.name().equals(role) && promptKey != null) {
            m.setPromptVersion(promptRegistry.version(promptKey));
        }
        try {
            messageMapper.insert(m);
            return m;
        } catch (DuplicateKeyException e) {
            return messageMapper.selectOne(Wrappers.<ChatMessage>lambdaQuery()
                    .eq(ChatMessage::getSessionId, sessionId)
                    .eq(ChatMessage::getClientMsgId, clientMsgId));
        }
    }

    /** 按客户端的幂等键找已有用户消息 */
    public ChatMessage findUserMessage(Long sessionId, String clientMsgId) {
        return messageMapper.selectOne(Wrappers.<ChatMessage>lambdaQuery()
                .eq(ChatMessage::getSessionId, sessionId)
                .eq(ChatMessage::getClientMsgId, clientMsgId));
    }

    /** 删除会话时连带清理消息 */
    public void deleteBySession(Long sessionId) {
        messageMapper.delete(Wrappers.<ChatMessage>lambdaQuery().eq(ChatMessage::getSessionId, sessionId));
    }

    /** 最近 N 条历史，给大模型做上下文 */
    public List<ChatMessage> history(Long sessionId, int limit) {
        List<ChatMessage> list = messageMapper.selectList(Wrappers.<ChatMessage>lambdaQuery()
                .eq(ChatMessage::getSessionId, sessionId)
                .orderByDesc(ChatMessage::getId)
                .last("limit " + Math.min(limit, 200)));
        Collections.reverse(list);
        return list;
    }

    /** 最近 N 条历史的响应映射（票 05b：api 层不触碰持久化实体，R2） */
    public List<MessageResponse> historyResponses(Long sessionId, int limit) {
        return history(sessionId, limit).stream().map(m -> ConversationAssembler.message(m, objectMapper)).toList();
    }

    /** 追加一条消息并映射为响应（坐席回复用，票 05b）；坐席消息非提示词产物，promptKey 恒为 null */
    public MessageResponse appendResponse(Long sessionId, String role, String content,
                              String clientMsgId, String toolCalls, String citations) {
        return ConversationAssembler.message(append(sessionId, role, content, clientMsgId, toolCalls, citations, null), objectMapper);
    }
}