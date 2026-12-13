package com.afterdesk.modules.agent.application;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent 的可调参数：工具最大迭代次数、每轮注入的历史条数等。
 * T8.5（ticket #13b）：各档模型可独立配置——模型名为空或缺省时用主模型（spring.ai.openai 自动装配）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "afterdesk.agent")
public class AgentProperties {

    private int maxToolIterations = 6;

    private int chunkSize = 12;

    /** 意图分类器模型名（T8.5）：空 = 与主模型同款 */
    private String classifierModel = "";

    /**
     * 各专家档模型名（T8.5），key = AgentTier 名称（BUSINESS / REFUND / KNOWLEDGE / HUMAN）；
     * 某档缺省或为空 = 与主模型同款。
     */
    private Map<String, String> expertModels = new LinkedHashMap<>();
}
