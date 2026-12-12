package com.afterdesk.modules.agent.application;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 结构化输出目标（PRD T8.1 / ticket #13a）：ChatClient.entity(IntentDecision.class) 解析。
 * JsonIgnoreProperties 容忍模型输出多余字段。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IntentDecision(IntentLabel intent, Double confidence) {

    /** 兜底决策（T8.1：分类失败一律「其他」0.0，对话不中断） */
    public static IntentDecision fallback() {
        return new IntentDecision(IntentLabel.OTHER, 0.0);
    }
}
