package com.afterdesk.modules.agent.application.routing;

import com.afterdesk.modules.conversation.application.TransferService;
import com.afterdesk.modules.agent.application.AgentProperties;
import com.afterdesk.modules.agent.application.AgentTier;
import com.afterdesk.modules.agent.application.IntentClassifier;
import com.afterdesk.modules.agent.application.IntentDecision;
import com.afterdesk.modules.agent.application.IntentLabel;
import com.afterdesk.modules.agent.application.ToolRuntime;
import com.afterdesk.platform.prompt.PromptRegistry;
import com.afterdesk.modules.agent.application.tools.OrderTools;
import com.afterdesk.modules.agent.application.tools.PolicyTools;
import com.afterdesk.modules.agent.application.tools.TicketTools;
import com.afterdesk.modules.agent.application.tools.TransferTools;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 图路由语义（ticket #13b / T8.2–T8.5）：
 * ① 闲聊进脚本档零模型（专家 LLM 调用数 = 0，分类恰好 1 次）；
 * ② 脚本档关键词逃生阀直调转人工（不经 agent，优先级按意图枚举查 D20 表）；
 * ③ 分类故障兜底「其他」进脚本档仍能转人工；
 * ④ 业务档路由到专家子图，答复与意图审计正确。
 */
class AgentGraphRoutingTest {

    /** 分类器 stub：不调真实模型；boom 模拟分类内部异常后按实现语义兜底 OTHER */
    static class StubClassifier extends IntentClassifier {
        IntentDecision next = IntentDecision.fallback();

        StubClassifier() {
            super(prompt -> { throw new IllegalStateException("classifier model unused in stub"); },
                    new AgentProperties());
        }

        @Override
        public IntentDecision classify(String question) {
            return next;
        }
    }

    /** 专家档模型 stub：计数 LLM 调用（闲聊档必须为 0），固定返回最终文本 */
    static class CountingExpertModel implements ChatModel {
        final AtomicInteger calls = new AtomicInteger();

        @Override
        public ChatResponse call(Prompt prompt) {
            calls.incrementAndGet();
            return new ChatResponse(List.of(new Generation(
                    new org.springframework.ai.chat.messages.AssistantMessage("专家答复"))));
        }

        @Override
        public reactor.core.publisher.Flux<ChatResponse> stream(Prompt prompt) {
            // 子图内部走流式（graphResponseStream）；stub 直接单元素流
            return reactor.core.publisher.Flux.just(call(prompt));
        }
    }

    CountingExpertModel expertModel = new CountingExpertModel();
    StubClassifier classifier = new StubClassifier();
    TransferService transferService = Mockito.mock(TransferService.class);
    ExpertAgents experts;
    ConversationGraph graph;

    @BeforeEach
    void setUp() throws Exception {
        PromptRegistry registry = new PromptRegistry();
        var load = PromptRegistry.class.getDeclaredMethod("load");
        load.setAccessible(true);
        load.invoke(registry);

        AgentProperties properties = new AgentProperties();
        experts = new ExpertAgents(expertModel, registry,
                new OrderTools(null), new TicketTools(null, null, null),
                new PolicyTools(null, com.afterdesk.modules.knowledge.application.LowConfidencePoolService.class.cast(Mockito.mock(com.afterdesk.modules.knowledge.application.LowConfidencePoolService.class))), new TransferTools(null), properties);
        experts.build();

        graph = new ConversationGraph(classifier, experts, transferService);
        graph.compile();
    }

    private ToolRuntime runtime() {
        return ToolRuntime.of(1L, 7L, noopSink());
    }

    private static FrameSinkPort noopSink() {
        return new FrameSinkPort() {
            @Override public void toSession(com.afterdesk.modules.conversation.domain.ChatFrame frame) { }
            @Override public void toUser(Long userId, com.afterdesk.modules.conversation.domain.ChatFrame frame) { }
            @Override public void broadcast(com.afterdesk.modules.conversation.domain.ChatFrame frame) { }
        };
    }

    @Test
    void chitchatGoesToScriptWithoutAnyExpertModelCall() {
        classifier.next = new IntentDecision(IntentLabel.CHITCHAT, 0.9);
        ToolRuntime rt = runtime();

        var state = graph.invoke("今天天气不错啊", "【用户最新消息】\n今天天气不错啊", rt);

        assertEquals(ConversationGraph.SCRIPT_REPLY, graph.extractReply(state),
                "闲聊固定话术，零专家模型调用");
        assertEquals(0, expertModel.calls.get(), "脚本档零模型");
        assertEquals(IntentLabel.CHITCHAT, rt.intentDecision().intent());
        assertTrue(rt.auditBuffer().stream().anyMatch(a -> "intent_classifier".equals(a.toolName())),
                "意图分类进审计");
    }

    @Test
    void humanKeywordEscapesDirectlyToTransfer() {
        classifier.next = new IntentDecision(IntentLabel.OTHER, 0.0);
        when(transferService.requestHuman(any(), any(), any(String.class), eq(IntentLabel.REQUEST_HUMAN.priority())))
                .thenReturn(3);
        ToolRuntime rt = runtime();

        var state = graph.invoke("帮我转接人工", "【用户最新消息】\n帮我转接人工", rt);

        verify(transferService).requestHuman(any(), any(), any(String.class), eq(IntentLabel.REQUEST_HUMAN.priority()));
        assertTrue(graph.extractReply(state).contains("第 3 位"), "逃生阀直调转人工，不经 agent");
        assertEquals(0, expertModel.calls.get(), "逃生阀零模型");
        assertTrue(rt.auditBuffer().stream().anyMatch(a -> "script_transfer".equals(a.toolName())),
                "逃生阀转人工留审计");
    }

    @Test
    void complaintKeywordGetsHighestPriorityIntent() {
        classifier.next = IntentDecision.fallback(); // 模拟分类故障兜底 OTHER
        when(transferService.requestHuman(any(), any(), any(String.class), eq(IntentLabel.COMPLAINT.priority())))
                .thenReturn(1);
        ToolRuntime rt = runtime();

        var state = graph.invoke("我要投诉你们", "【用户最新消息】\n我要投诉你们", rt);

        verify(transferService).requestHuman(any(), any(), any(String.class), eq(IntentLabel.COMPLAINT.priority()));
        assertTrue(graph.extractReply(state).contains("转接人工客服"), "分类故障兜底后仍能转人工（逃生阀）");
    }

    @Test
    void escapeFailureStillRepliesInsteadOfThrowing() {
        classifier.next = new IntentDecision(IntentLabel.OTHER, 0.0);
        when(transferService.requestHuman(any(), any(), any(String.class), anyInt()))
                .thenThrow(new RuntimeException("db down"));
        ToolRuntime rt = runtime();

        var state = graph.invoke("找人工", "【用户最新消息】\n找人工", rt);

        assertTrue(graph.extractReply(state).contains("转接人工客服失败"), "逃生阀失败不中断轮次");
        assertTrue(rt.auditBuffer().stream()
                        .filter(a -> "script_transfer".equals(a.toolName()))
                        .findFirst().map(a -> !a.success()).orElse(false),
                "失败审计行 success=false");
    }

    @Test
    void businessIntentRoutesToExpertSubgraph() {
        classifier.next = new IntentDecision(IntentLabel.ORDER_QUERY, 0.8);
        ToolRuntime rt = runtime();

        var state = graph.invoke("查一下我的订单", "【用户最新消息】\n查一下我的订单", rt);

        assertEquals("专家答复", graph.extractReply(state), "业务档走专家子图");
        assertEquals(1, expertModel.calls.get(), "专家档恰好一次 LLM 调用");
        assertNotNull(rt.intentDecision());
        assertTrue(rt.auditBuffer().stream().anyMatch(a -> "intent_classifier".equals(a.toolName())));
    }

    @Test
    void graphCompilesAndPrintsMermaid() {
        // compile() 在 setUp 已执行：这里断言提取器对空/空态结果的行为，防 NPE
        assertEquals("", graph.extractReply(java.util.Optional.empty()));
        assertEquals("", graph.extractReply(java.util.Optional.of(
                new com.alibaba.cloud.ai.graph.OverAllState(Map.of()))));
    }

    @Test
    void promptKeyMappingMatchesBuiltExperts() {
        // 档位→提示词的单一事实源：AI 行 prompt_version 落库语义依赖此映射与 buildExpert 一致；
        // 脚本档零模型无提示词，必须落 null（不冒用任何专家版本）
        assertEquals("query-expert", experts.promptKey(AgentTier.BUSINESS));
        assertEquals("aftersale-expert", experts.promptKey(AgentTier.REFUND));
        assertEquals("knowledge-expert", experts.promptKey(AgentTier.KNOWLEDGE));
        assertEquals("human-expert", experts.promptKey(AgentTier.HUMAN));
        assertNull(experts.promptKey(AgentTier.SCRIPT), "脚本档零模型，无提示词");
        assertEquals(Map.of("business_agent", "query-expert",
                "refund_agent", "aftersale-expert",
                "knowledge_agent", "knowledge-expert",
                "human_agent", "human-expert"), experts.expertPrompts());
    }
}
