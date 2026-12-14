package com.afterdesk.modules.agent.application.routing;

import com.afterdesk.chat.transfer.TransferService;
import com.afterdesk.modules.agent.application.AgentTier;
import com.afterdesk.modules.agent.application.IntentClassifier;
import com.afterdesk.modules.agent.application.IntentDecision;
import com.afterdesk.modules.agent.application.IntentLabel;
import com.afterdesk.modules.agent.application.ToolRuntime;
import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.GraphRepresentation;
import com.alibaba.cloud.ai.graph.KeyStrategyFactory;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.state.strategy.AppendStrategy;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncEdgeAction.edge_async;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeActionWithConfig.node_async;

/**
 * 对话路由图（PRD T8.2 / ticket #13b）：classify_intent 分类节点 → 五档条件边 →
 * 四个专家 agent 子图（ReactAgent 经框架自带 asNode 适配挂载）+ 零模型脚本档。
 *
 * <p>状态键（父图 KeyStrategy）：{@code user_question}/{@code turn_input}/{@code intent}/
 * {@code reply} 替换写入，{@code messages} 追加（专家档把渲染后的本轮输入作为 UserMessage
 * 放入，ReactAgent 子图经 includeContents 接收并把答复合并回父图）。
 *
 * <p>逃生阀（D25）：分类故障兜底「其他」进脚本档；脚本档内关键词规则直调
 * {@code TransferService.requestHuman}，不经 agent——零模型档没有 tool calling，
 * 挂工具是空转，所以转人工必须在节点代码里直接完成。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationGraph {

    public static final String KEY_QUESTION = "user_question";
    public static final String KEY_TURN_INPUT = "turn_input";
    public static final String KEY_INTENT = "intent";
    public static final String KEY_MESSAGES = "messages";
    public static final String KEY_REPLY = "reply";

    /** 脚本档固定话术（零模型）：引导用户说出可处理的诉求，或说「转人工」 */
    static final String SCRIPT_REPLY = """
            您好，我是 AfterDesk 售后助手，可以帮您查订单、查物流、申请退款退货、解答售后政策。\
            请直接描述您遇到的问题；如需人工客服，请说「转人工」。""";

    /** 脚本档逃生阀关键词（D25）：命中即不经模型直调转人工 */
    private static final List<String> COMPLAINT_KEYWORDS = List.of("投诉", "差评", "要说法", "12315");
    private static final List<String> HUMAN_KEYWORDS = List.of("转人工", "人工", "真人", "客服");

    private final IntentClassifier classifier;
    private final ExpertAgents experts;
    private final TransferService transferService;

    private CompiledGraph compiled;

    /** 装配并编译路由图；启动即打印 Mermaid 结构供人工核对（票面验收项） */
    @PostConstruct
    void compile() throws Exception {
        StateGraph graph = new StateGraph("afterdesk_router", keyStrategies());
        graph.addNode("classify_intent", node_async(this::classify));
        graph.addNode("script", node_async(this::script));
        graph.addNode("business_agent", experts.business().asNode(true, false));
        graph.addNode("refund_agent", experts.refund().asNode(true, false));
        graph.addNode("knowledge_agent", experts.knowledge().asNode(true, false));
        graph.addNode("human_agent", experts.human().asNode(true, false));

        graph.addEdge(START, "classify_intent");
        // 五档条件边（D13）：映射 key = AgentTier.name()
        graph.addConditionalEdges("classify_intent", edge_async(this::route), Map.of(
                "BUSINESS", "business_agent",
                "REFUND", "refund_agent",
                "HUMAN", "human_agent",
                "KNOWLEDGE", "knowledge_agent",
                "SCRIPT", "script"));
        graph.addEdge("script", END);
        graph.addEdge("business_agent", END);
        graph.addEdge("refund_agent", END);
        graph.addEdge("knowledge_agent", END);
        graph.addEdge("human_agent", END);

        compiled = graph.compile();
        String mermaid = compiled.getGraph(GraphRepresentation.Type.MERMAID, "afterdesk-router", true).content();
        log.info("agent routing graph compiled:\n{}", mermaid);
    }

    /**
     * 跑一轮：question 是消解后问题（分类读它），turnInput 是渲染后的完整模型输入
     * （【此前进展】+【最近对话】+【最新消息】）。runtime 经 metadata 进入各节点与子图工具。
     */
    public Optional<OverAllState> invoke(String question, String turnInput, ToolRuntime runtime) {
        RunnableConfig config = RunnableConfig.builder()
                .threadId("s-" + runtime.sessionId())
                .addMetadata("runtime", runtime)
                .build();
        return compiled.invoke(Map.of(KEY_QUESTION, question, KEY_TURN_INPUT, turnInput), config);
    }

    /**
     * 提取答复文本：优先 reply key（专家档是 AssistantMessage、脚本档是 String）；
     * 都没有时回退取 messages 里最后一条 AssistantMessage（outputKey 未生效的兜底）。
     */
    public String extractReply(Optional<OverAllState> result) {
        if (result.isEmpty()) {
            return "";
        }
        OverAllState state = result.get();
        Object reply = state.value(KEY_REPLY).orElse(null);
        if (reply instanceof AssistantMessage am) return am.getText();
        if (reply instanceof String s) return s;
        return state.value(KEY_MESSAGES)
                .map(msgs -> ((List<?>) msgs).stream()
                        .filter(m -> m instanceof AssistantMessage)
                        .map(m -> (AssistantMessage) m)
                        .reduce((first, second) -> second)
                        .map(AssistantMessage::getText)
                        .orElse(""))
                .orElse("");
    }

    /** 分类节点：单轮恰好一次分类（shadow 钩子已移除）；结果写 state 并落意图审计行 */
    private Map<String, Object> classify(OverAllState state, RunnableConfig config) throws Exception {
        String question = state.value(KEY_QUESTION, String.class).orElse("");
        ToolRuntime runtime = runtime(config);
        long start = System.currentTimeMillis();
        IntentDecision decision = classifier.classify(question);
        long cost = System.currentTimeMillis() - start;
        log.info("intent routed session={} intent={} confidence={} tier={} priority={} costMs={}",
                runtime.sessionId(), decision.intent(), decision.confidence(),
                decision.intent().tier(), decision.intent().priority(), cost);
        runtime.setIntentDecision(decision);
        runtime.recordIntentAudit(question, decision, cost);
        // 观测打标（ticket #15）：意图/置信度/路由档位写入当前 span，Langfuse 里每轮可见
        com.afterdesk.modules.agent.application.TraceTagger.tagIntent(runtime.sessionId(), decision, cost);
        // 专家档靠 messages 传话：渲染后的本轮输入作为本轮 UserMessage（子图 includeContents 接收）
        return Map.of(KEY_INTENT, decision.intent(),
                KEY_MESSAGES, List.of(new UserMessage(state.value(KEY_TURN_INPUT, String.class).orElse(question))));
    }

    /** 条件边动作：意图 → 五档枚举名（与 mappings 的 key 对齐） */
    private String route(OverAllState state) {
        IntentLabel intent = state.value(KEY_INTENT, IntentLabel.class).orElse(IntentLabel.OTHER);
        return intent.tier().name();
    }

    /**
     * 脚本档（T8.4 / D25）：零模型固定话术；含「人工/投诉」类关键词时逃生阀直调转人工，
     * 优先级按关键词映射的意图枚举（D20），不经任何 agent。
     */
    private Map<String, Object> script(OverAllState state, RunnableConfig config) throws Exception {
        String question = state.value(KEY_QUESTION, String.class).orElse("");
        ToolRuntime runtime = runtime(config);
        long start = System.currentTimeMillis();

        IntentLabel intent = hitKeyword(question);
        if (intent == null) {
            return Map.of(KEY_REPLY, SCRIPT_REPLY);
        }
        try {
            int pos = transferService.requestHuman(runtime.userId(), runtime.sessionId(),
                    "对话中出现「人工/投诉」关键词，命中脚本档逃生阀", intent);
            runtime.recordAudit("script_transfer",
                    Map.of("question", question, "intent", intent.name()),
                    Map.of("position", pos, "intent", intent.name(), "priority",
                            TransferService.PRIORITY.get(intent)),
                    true, (int) (System.currentTimeMillis() - start));
            return Map.of(KEY_REPLY, "已为您转接人工客服，当前排队第 " + pos + " 位，请稍候。");
        } catch (Exception e) {
            // 逃生阀失败不能吞掉轮次：明确报错文案走正常答复落库（编排层会推 AI_DONE）
            log.error("script escape transfer failed session={}: {}", runtime.sessionId(), e.getMessage());
            runtime.recordAudit("script_transfer",
                    Map.of("question", question, "intent", intent.name()),
                    Map.of("error", String.valueOf(e.getMessage())),
                    false, (int) (System.currentTimeMillis() - start));
            return Map.of(KEY_REPLY, "转接人工客服失败，请稍后重试或直接说「转人工」。");
        }
    }

    /** 逃生阀关键词匹配：先查投诉词（优先级最高），再查人工词；未命中返回 null */
    private IntentLabel hitKeyword(String question) {
        if (question == null) return null;
        for (String kw : COMPLAINT_KEYWORDS) {
            if (question.contains(kw)) return IntentLabel.COMPLAINT;
        }
        for (String kw : HUMAN_KEYWORDS) {
            if (question.contains(kw)) return IntentLabel.REQUEST_HUMAN;
        }
        return null;
    }

    /** 从 RunnableConfig metadata 取回本轮 ToolRuntime（D16 通道，与工具同一来源） */
    private ToolRuntime runtime(RunnableConfig config) {
        Object value = config.metadata("runtime").orElse(null);
        if (value instanceof ToolRuntime rt) return rt;
        throw new IllegalStateException("RunnableConfig 中缺少 runtime（图节点只能在带 ToolRuntime 的轮次内执行）");
    }

    /** 父图状态键策略：messages 追加（多档可能贡献消息），其余替换 */
    private static KeyStrategyFactory keyStrategies() {
        Map<String, com.alibaba.cloud.ai.graph.KeyStrategy> m = new LinkedHashMap<>();
        m.put(KEY_QUESTION, new ReplaceStrategy());
        m.put(KEY_TURN_INPUT, new ReplaceStrategy());
        m.put(KEY_INTENT, new ReplaceStrategy());
        m.put(KEY_MESSAGES, new AppendStrategy());
        m.put(KEY_REPLY, new ReplaceStrategy());
        return () -> m;
    }
}
