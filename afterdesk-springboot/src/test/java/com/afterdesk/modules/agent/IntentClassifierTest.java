package com.afterdesk.modules.agent;

import com.afterdesk.modules.agent.application.AgentProperties;
import com.afterdesk.modules.agent.application.IntentClassifier;
import com.afterdesk.modules.agent.application.IntentDecision;
import com.afterdesk.modules.agent.application.IntentLabel;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 意图分类器语义回归网（ticket #13a / T8.1）。
 *
 * 契约：九类枚举 + 置信度 clamp [0,1] + 任何故障兜底「其他」（OTHER, 0.0）——
 * 分类失败绝不能中断对话（shadow 模式只观察）。
 * structured output 经 ChatClient.entity() 解析；stub 模型返回程序化文本。
 */
class IntentClassifierTest {

    private static ChatModel modelReturning(String text) {
        return prompt -> new ChatResponse(List.of(new Generation(
                new org.springframework.ai.chat.messages.AssistantMessage(text))));
    }

    private static ChatModel modelThrowing() {
        return prompt -> {
            throw new IllegalStateException("llm down");
        };
    }

    @Test
    void parsesStructuredOutputAndClampsConfidence() {
        IntentClassifier classifier = new IntentClassifier(modelReturning("{\"intent\":\"COMPLAINT\",\"confidence\":1.5}"), new AgentProperties());
        IntentDecision d = classifier.classify("你们怎么回事，太气人了");
        assertEquals(IntentLabel.COMPLAINT, d.intent());
        assertEquals(1.0, d.confidence(), "置信度必须 clamp 到 [0,1]");
    }

    @Test
    void clampsNegativeConfidenceToZero() {
        IntentClassifier classifier = new IntentClassifier(modelReturning("{\"intent\":\"ORDER_QUERY\",\"confidence\":-0.3}"), new AgentProperties());
        IntentDecision d = classifier.classify("查一下我的订单");
        assertEquals(IntentLabel.ORDER_QUERY, d.intent());
        assertEquals(0.0, d.confidence());
    }

    @Test
    void malformedJsonFallsBackToOther() {
        IntentClassifier classifier = new IntentClassifier(modelReturning("我觉得这个问题应该分成两类来讨论"), new AgentProperties());
        IntentDecision d = classifier.classify("在吗");
        assertEquals(IntentLabel.OTHER, d.intent());
        assertEquals(0.0, d.confidence());
    }

    @Test
    void unknownIntentLabelFallsBackToOther() {
        IntentClassifier classifier = new IntentClassifier(modelReturning("{\"intent\":\"NOVEL_CLASS\",\"confidence\":0.9}"), new AgentProperties());
        IntentDecision d = classifier.classify("测试");
        assertEquals(IntentLabel.OTHER, d.intent());
        assertEquals(0.0, d.confidence());
    }

    @Test
    void modelFailureFallsBackToOther() {
        IntentClassifier classifier = new IntentClassifier(modelThrowing(), new AgentProperties());
        IntentDecision d = classifier.classify("我要退货");
        assertEquals(IntentLabel.OTHER, d.intent());
        assertEquals(0.0, d.confidence());
    }

    @Test
    void missingConfidenceDefaultsToZero() {
        IntentClassifier classifier = new IntentClassifier(modelReturning("{\"intent\":\"CHITCHAT\"}"), new AgentProperties());
        IntentDecision d = classifier.classify("今天天气不错啊");
        assertEquals(IntentLabel.CHITCHAT, d.intent());
        assertEquals(0.0, d.confidence());
    }
}
