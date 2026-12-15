package com.afterdesk.modules.conversation.application;

import com.afterdesk.modules.conversation.adapter.persistence.ChatMessage;
import com.afterdesk.modules.conversation.application.reply.LlmErrors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 指代消解（PRD T7.3 / ticket #12）：把「它/这个/那个订单」这类依赖上文的提问改写为
 * 自足问题，让模型（及其工具调用）拿到无歧义输入。
 *
 * <p>回退纪律：LLM 故障/超时/错误样输出/空输出一律回退原文——消解是增强不是依赖，
 * 任何失败都不能中断一轮对话，也不能改变用户消息的落库内容（两路分离：模型看消解后
 * 问题，分类/审计/落库保留原话）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConversationReferenceResolver {

    private final ChatModel chatModel;

    public String resolve(List<ChatMessage> history, String question) {
        // 无上文则无指代可消解：跳过 LLM 调用（首轮对话零额外延迟）
        if (history == null || history.isEmpty()) return question;
        try {
            StringBuilder dialogue = new StringBuilder();
            history.stream()
                    .filter(m -> m.getContent() != null && !m.getContent().isBlank())
                    .skip(Math.max(0, history.size() - 6L))
                    .forEach(m -> dialogue.append(m.getRole()).append("：")
                            .append(LlmErrors.abbreviate(m.getContent())).append('\n'));

            String prompt = """
                    根据对话上文，把用户的最新问题改写为不含指代、可以独立理解的完整问题。
                    规则：只输出改写后的问题本身，不要解释；如果问题已经自足，原样输出它。
                    对话上文：
                    %s
                    用户最新问题：%s
                    """.formatted(dialogue, question);
            String out = chatModel.call(prompt);
            if (out == null || out.isBlank()) return question;
            String trimmed = out.trim();
            if (LlmErrors.looksLikeError(trimmed)) return question;
            return trimmed;
        } catch (Exception e) {
            log.warn("reference resolve failed, fallback to original: {}", e.getMessage());
            return question;
        }
    }
}
