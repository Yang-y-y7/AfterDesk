package com.afterdesk.modules.conversation.application;

import com.afterdesk.modules.conversation.adapter.persistence.ChatSession;
import com.afterdesk.modules.conversation.adapter.mapper.ChatSessionMapper;
import com.afterdesk.modules.conversation.application.ChatMessageService;
import com.afterdesk.modules.conversation.application.reply.LlmErrors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 滚动摘要（PRD T7.1 / ticket #12，D19）：复用 chat_session.ai_summary JSON 字段的
 * rolling key，每轮对话结束后异步生成——不新增列、不阻塞对话主流程。
 *
 * <p>读（本轮开始）与写（本轮结束）经 {@link SessionSummaryCodec} 双 key 结构与
 * 交接摘要（handoff）互不覆盖；生成失败仅告警，保留上一轮摘要。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RollingSummaryService {

    private final ChatSessionMapper sessionMapper;
    private final ChatMessageService messageService;
    private final ChatModel chatModel;

    /** 本轮开始时读取既有滚动摘要（供模型输入的「此前进展」段落），无则 null */
    public String current(Long sessionId) {
        ChatSession s = sessionMapper.selectById(sessionId);
        return s == null ? null : SessionSummaryCodec.readRolling(s.getAiSummary());
    }

    /** 每轮结束异步生成：读最新窗口 + 旧摘要 → LLM 浓缩 → 写回 rolling key */
    public void regenerateAsync(Long sessionId) {
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            java.util.Map<String, String> mdc = org.slf4j.MDC.getCopyOfContextMap();
            if (mdc != null) org.slf4j.MDC.setContextMap(mdc);
            try {
                regenerate(sessionId);
            } catch (Exception e) {
                log.warn("rolling summary regenerate failed session={}: {}", sessionId, e.getMessage());
            } finally {
                org.slf4j.MDC.clear();
            }
        });
    }

    private void regenerate(Long sessionId) {
        ChatSession s = sessionMapper.selectById(sessionId);
        if (s == null) return;
        String previous = SessionSummaryCodec.readRolling(s.getAiSummary());
        List<com.afterdesk.modules.conversation.adapter.persistence.ChatMessage> history = messageService.history(sessionId, 20);
        if (history.isEmpty()) return;

        StringBuilder dialogue = new StringBuilder();
        for (com.afterdesk.modules.conversation.adapter.persistence.ChatMessage m : history) {
            dialogue.append(m.getRole()).append("：")
                    .append(LlmErrors.abbreviate(m.getContent())).append('\n');
        }
        String prompt = """
                下面是一段电商售后的对话记录。请用不超过 3 句话总结当前进展：
                用户的诉求是什么、已经处理了什么、还待处理什么。
                这段总结会在下一轮对话中作为「此前进展」背景，帮助模型理解指代（如"它/这个"）。
                只输出总结本身。
                %s
                """.formatted(dialogue);
        String out = chatModel.call(prompt);
        if (out == null || LlmErrors.looksLikeError(out) || out.isBlank()) {
            log.warn("rolling summary generation degraded session={}", sessionId);
            return;
        }

        String updated = SessionSummaryCodec.withRolling(
                s.getAiSummary(), out.trim(), LocalDateTime.now().toString());
        ChatSession patch = new ChatSession();
        patch.setId(sessionId);
        patch.setAiSummary(updated);
        sessionMapper.updateById(patch);
        log.debug("rolling summary updated session={} len={}", sessionId, out.trim().length());
    }
}
