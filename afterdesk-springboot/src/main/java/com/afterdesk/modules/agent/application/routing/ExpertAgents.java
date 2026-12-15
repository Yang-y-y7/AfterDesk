package com.afterdesk.modules.agent.application.routing;

import com.afterdesk.modules.agent.application.AgentProperties;
import com.afterdesk.modules.agent.application.AgentTier;
import com.afterdesk.platform.prompt.PromptRegistry;
import com.afterdesk.modules.agent.application.tools.OrderTools;
import com.afterdesk.modules.agent.application.tools.PolicyTools;
import com.afterdesk.modules.agent.application.tools.TicketTools;
import com.afterdesk.modules.agent.application.tools.TransferTools;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 四专家 agent（PRD T8.3 / ticket #13b）：业务查询 / 售后退款 / 知识 / 转人工。
 *
 * <p>各自独立 system prompt + 工具子集 + 可独立配模型（{@code afterdesk.agent.expert-models.*}，
 * 空则与主模型同款）。{@code TransferTools} 是所有 LLM 档的基座工具（D25 逃生阀：
 * 任何档位内模型判断必须转人工时都能调到转人工）。
 *
 * <p>结果统一写 {@code reply} key（outputKey + ReplaceStrategy），父图从该 key 取答复文本。
 * {@code includeContents(true)}：父图把渲染后的本轮输入作为 messages 传入子图。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpertAgents {

    private final ChatModel chatModel;
    private final PromptRegistry promptRegistry;
    private final OrderTools orderTools;
    private final TicketTools ticketTools;
    private final PolicyTools policyTools;
    private final TransferTools transferTools;
    private final AgentProperties properties;

    private ReactAgent business;
    private ReactAgent refund;
    private ReactAgent knowledge;
    private ReactAgent human;

    /** 启动时装配四个专家子图（编译期发现问题，不让首轮对话才炸） */
    @PostConstruct
    void build() {
        business = buildExpert("business_agent", promptKey(AgentTier.BUSINESS), List.of(orderTools, transferTools), "BUSINESS");
        // 售后档挂政策检索：含「退货/退款」字眼的政策咨询（运费谁出、几天能退）会被分类到本档
        //（IntentClassifier 边界设计），而知识库内容恰恰全是售后政策——不挂 PolicyTools 这类问题永远到不了 RAG
        refund = buildExpert("refund_agent", promptKey(AgentTier.REFUND), List.of(ticketTools, policyTools, transferTools), "REFUND");
        knowledge = buildExpert("knowledge_agent", promptKey(AgentTier.KNOWLEDGE), List.of(policyTools, transferTools), "KNOWLEDGE");
        human = buildExpert("human_agent", promptKey(AgentTier.HUMAN), List.of(transferTools), "HUMAN");
        log.info("expert agents built: business/refund/knowledge/human");
    }

    /**
     * 构建一个专家 agent。
     *
     * @param name      图节点 / agent 名
     * @param promptKey 提示词 key（prompts/{key}.st）
     * @param toolBeans 工具子集（挂载的 @Tool 组件实例）
     * @param tier      AgentTier 名称，用于查独立模型配置
     */
    private ReactAgent buildExpert(String name, String promptKey, List<Object> toolBeans, String tier) {
        var builder = ReactAgent.builder()
                .name(name)
                .model(chatModel)
                .instruction(promptRegistry.content(promptKey))
                .outputKey(ConversationGraph.KEY_REPLY)
                .outputKeyStrategy(new ReplaceStrategy())
                .includeContents(true)
                .methodTools(toolBeans.toArray());
        String model = properties.getExpertModels().get(tier);
        if (model != null && !model.isBlank()) {
            builder.chatOptions(OpenAiChatOptions.builder().model(model).build());
        }
        return builder.build();
    }

    public ReactAgent business() { return business; }

    public ReactAgent refund() { return refund; }

    public ReactAgent knowledge() { return knowledge; }

    public ReactAgent human() { return human; }

    /**
     * 按路由档位返回实际生成答复的提示词 key；SCRIPT 档零模型无提示词，返回 null。
     * buildExpert 与 expertPrompts 均派生自本方法（档位→提示词的单一事实源），
     * AI 行 prompt_version 语义修正后，落库的版本号即来源于此。
     */
    public String promptKey(AgentTier tier) {
        return switch (tier) {
            case BUSINESS -> "query-expert";
            case REFUND -> "aftersale-expert";
            case KNOWLEDGE -> "knowledge-expert";
            case HUMAN -> "human-expert";
            case SCRIPT -> null;
        };
    }

    /** 供 Mermaid 核对用：节点名 → 提示词 key 的映射（派生自 promptKey） */
    public Map<String, String> expertPrompts() {
        return Map.of("business_agent", promptKey(AgentTier.BUSINESS),
                "refund_agent", promptKey(AgentTier.REFUND),
                "knowledge_agent", promptKey(AgentTier.KNOWLEDGE),
                "human_agent", promptKey(AgentTier.HUMAN));
    }
}
