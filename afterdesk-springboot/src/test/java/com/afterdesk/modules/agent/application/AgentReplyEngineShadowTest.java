package com.afterdesk.modules.agent.application;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * shadow 分类钩子的开关语义（ticket #13a / T8.1，v1.2 / R3）：
 * ① 默认开启——单轮恰好一次分类调用，回复正常返回（分类不驱动路由）；
 * ② 关闭后——单轮零额外分类调用；
 * ③ 分类模型故障——兜底 OTHER，对话不中断。
 */
class AgentReplyEngineShadowTest {

    /** agent 主模型的 stub：总是返回最终文本（不触发工具循环） */
    private static ChatModel answerModel() {
        return prompt -> new ChatResponse(List.of(new Generation(
                new org.springframework.ai.chat.messages.AssistantMessage("完成"))));
    }

    /** 计数分类器：覆盖 classify 记录调用次数；modelThrows 模拟分类模型故障（走真实兜底路径） */
    static class CountingClassifier extends IntentClassifier {
        final AtomicInteger calls = new AtomicInteger();
        boolean modelThrows;

        CountingClassifier() {
            super(prompt -> {
                throw new IllegalStateException("classifier model unused in override");
            });
        }

        @Override
        public IntentDecision classify(String question) {
            calls.incrementAndGet();
            if (modelThrows) return IntentDecision.fallback();
            return new IntentDecision(IntentLabel.CHITCHAT, 0.8);
        }
    }

    private static AgentReplyEngine engine(CountingClassifier classifier, AgentProperties properties) {
        // 无 Spring 上下文：反射触发 @PostConstruct 的 load()（包私有且在 prompt 子包，
        // 与 engine.loadPrompt() 分属两个包，无法同包直调——测试侧反射是唯一不改动生产的路径）
        var registry = new com.afterdesk.modules.agent.application.prompt.PromptRegistry();
        try {
            var load = com.afterdesk.modules.agent.application.prompt.PromptRegistry.class
                    .getDeclaredMethod("load");
            load.setAccessible(true);
            load.invoke(registry);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("无法触发提示词加载", e);
        }
        AgentReplyEngine engine = new AgentReplyEngine(answerModel(),
                new com.afterdesk.modules.agent.application.tools.OrderTools(null),
                new com.afterdesk.modules.agent.application.tools.TicketTools(null, null, null),
                new com.afterdesk.modules.agent.application.tools.PolicyTools(null),
                new com.afterdesk.modules.agent.application.tools.TransferTools(null),
                properties,
                registry,
                null,
                classifier,
                new SimpleMeterRegistry());
        engine.loadPrompt();
        return engine;
    }

    private static com.afterdesk.chat.reply.ReplyContext ctx() {
        return com.afterdesk.chat.reply.ReplyContext.builder()
                .sessionId(7L).userId(1L).userContent("今天天气不错啊")
                .history(List.of())
                .sink(noopSink())  // no-op 出站视图（生产中由 WsConnectionGate 提供，永不为 null）
                .build();
    }

    private static com.afterdesk.modules.conversation.domain.port.FrameSinkPort noopSink() {
        return new com.afterdesk.modules.conversation.domain.port.FrameSinkPort() {
            @Override public void toSession(com.afterdesk.modules.conversation.domain.ChatFrame frame) { }
            @Override public void toUser(Long userId, com.afterdesk.modules.conversation.domain.ChatFrame frame) { }
            @Override public void broadcast(com.afterdesk.modules.conversation.domain.ChatFrame frame) { }
        };
    }

    @Test
    void shadowEnabledClassifiesOnceAndReplyUninterrupted() throws Exception {
        CountingClassifier classifier = new CountingClassifier();
        AgentReplyEngine engine = engine(classifier, new AgentProperties()); // 默认 shadow=true

        com.afterdesk.chat.reply.ReplyResult result = engine.reply(ctx());

        assertEquals("完成", result.text(), "shadow 分类不影响回复主流程");
        assertEquals(1, classifier.calls.get(), "单轮恰好一次分类调用");
    }

    @Test
    void shadowDisabledSkipsClassificationEntirely() throws Exception {
        CountingClassifier classifier = new CountingClassifier();
        AgentProperties properties = new AgentProperties();
        properties.setClassifierShadow(false);
        AgentReplyEngine engine = engine(classifier, properties);

        com.afterdesk.chat.reply.ReplyResult result = engine.reply(ctx());

        assertEquals("完成", result.text());
        assertEquals(0, classifier.calls.get(), "关闭后单轮零额外分类调用");
    }

    @Test
    void classifierModelFailureFallsBackAndTurnContinues() throws Exception {
        CountingClassifier classifier = new CountingClassifier();
        classifier.modelThrows = true;
        AgentReplyEngine engine = engine(classifier, new AgentProperties());

        com.afterdesk.chat.reply.ReplyResult result = engine.reply(ctx());

        assertEquals("完成", result.text(), "分类故障兜底 OTHER，对话不中断");
        assertEquals(1, classifier.calls.get());
    }
}
