package com.afterdesk.modules.conversation.application;

import com.afterdesk.modules.conversation.adapter.persistence.ChatMessage;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 指代消解回退语义（ticket #12 / T7.3）：LLM 改写失败一律回退原文——
 * 消解是增强不是依赖，任何故障都不能让一轮对话中断或改变用户消息落库内容。
 */
class ConversationReferenceResolverTest {

    private static ChatResponse text(String content) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(content))));
    }

    /** 可编程 stub 模型：调用计数 + 可切换抛异常 / 返回错误样文案 / 返回改写文本 */
    static class ScriptedModel implements ChatModel {
        final AtomicInteger calls = new AtomicInteger();
        boolean throwOnCall;
        boolean returnErrorText;

        @Override
        public ChatResponse call(Prompt prompt) {
            calls.incrementAndGet();
            if (throwOnCall) throw new IllegalStateException("llm down");
            if (returnErrorText) return text("Error: Free quota exhausted");
            return text("它是指订单 A001 的退款进度");
        }
    }

    private static List<ChatMessage> history(String... rolesAndTexts) {
        List<ChatMessage> list = new java.util.ArrayList<>();
        for (int i = 0; i < rolesAndTexts.length; i += 2) {
            ChatMessage m = new ChatMessage();
            m.setRole(rolesAndTexts[i]);
            m.setContent(rolesAndTexts[i + 1]);
            list.add(m);
        }
        return list;
    }

    @Test
    void rewritesQuestionViaLlm() {
        ScriptedModel model = new ScriptedModel();
        ConversationReferenceResolver resolver = new ConversationReferenceResolver(model);
        String resolved = resolver.resolve(
                history("USER", "我买的手机壳发过来了", "AI", "已为您查到订单 A001 已发货"),
                "它的物流到哪了");
        assertEquals("它是指订单 A001 的退款进度", resolved);
        assertEquals(1, model.calls.get());
    }

    @Test
    void fallsBackToOriginalWhenLlmThrows() {
        ScriptedModel model = new ScriptedModel();
        model.throwOnCall = true;
        ConversationReferenceResolver resolver = new ConversationReferenceResolver(model);
        String original = "它的物流到哪了";
        assertEquals(original, resolver.resolve(
                history("USER", "查订单 A001"), original), "LLM 故障必须回退原文，对话不能中断");
    }

    @Test
    void fallsBackWhenOutputLooksLikeError() {
        ScriptedModel model = new ScriptedModel();
        model.returnErrorText = true;
        ConversationReferenceResolver resolver = new ConversationReferenceResolver(model);
        String original = "它还能退吗";
        assertEquals(original, resolver.resolve(history("USER", "买了手机壳"), original));
    }

    @Test
    void noHistorySkipsLlmEntirely() {
        ScriptedModel model = new ScriptedModel();
        ConversationReferenceResolver resolver = new ConversationReferenceResolver(model);
        String original = "你好";
        assertEquals(original, resolver.resolve(List.of(), original));
        assertEquals(original, resolver.resolve(null, original));
        assertEquals(0, model.calls.get(), "首轮对话无上文，不应消耗 LLM 调用");
    }

    @Test
    void blankLlmOutputFallsBack() {
        ScriptedModel model = new ScriptedModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                calls.incrementAndGet();
                return text("   ");
            }
        };
        ConversationReferenceResolver resolver = new ConversationReferenceResolver(model);
        String original = "它多久能到";
        assertEquals(original, resolver.resolve(history("USER", "下单了"), original));
        assertTrue(model.calls.get() > 0);
    }
}
