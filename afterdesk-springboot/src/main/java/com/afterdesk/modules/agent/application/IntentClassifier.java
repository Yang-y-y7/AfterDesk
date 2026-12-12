package com.afterdesk.modules.agent.application;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;

/**
 * 意图分类器（PRD T8.1 / ticket #13a）：九类 + 置信度 clamp [0,1] + 失败兜底「其他」。
 *
 * <p>structured output：ChatClient.entity(IntentDecision.class) 解析模型 JSON。
 * 提示词含业务边界案例（售后=换货/保修，无维修；情绪激动计入投诉；明确找客服计入人工）。
 *
 * <p>#13a 阶段为 shadow 观察：结果只进日志与审计（见 AgentReplyEngine 挂点），
 * 不驱动路由；#13b 图路由直接消费本类的决策。
 */
@Slf4j
@Service
public class IntentClassifier {

    private static final String PROMPT = """
            你是电商售后客服的意图分类器。把用户消息分为以下九类之一，并给出 0 到 1 的置信度。
            分类定义与边界案例：
            - LOGISTICS：查物流、快递到哪了、什么时候签收
            - ORDER_QUERY：查订单状态、订单详情、下单记录（不含物流轨迹，物流单独归 LOGISTICS）
            - REFUND_RETURN：退款、退货、退运费
            - AFTER_SALE：换货、保修、商品质量问题处理（注意：没有"维修"这个类，维修诉求归 AFTER_SALE）
            - COMPLAINT：投诉、情绪激动、威胁差评、要说法
            - REQUEST_HUMAN：明确要求转人工/找真人客服/别让机器人回
            - PRODUCT_CONSULT：商品咨询（能不能退、谁出运费这类政策问题不算，归 AFTER_SALE/REFUND_RETURN）
            - CHITCHAT：闲聊、问候、与购物售后无关
            - OTHER：以上都不是
            只输出 JSON：{"intent":"<九类英文枚举之一>","confidence":<0到1的数字>}
            用户消息：%s
            """;

    private final ChatClient chatClient;

    public IntentClassifier(ChatModel chatModel) {
        this.chatClient = ChatClient.builder(chatModel).build();
    }

    /** 分类一条（已消解的）用户消息；任何故障返回 OTHER/0.0，绝不抛出 */
    public IntentDecision classify(String question) {
        try {
            IntentDecision d = chatClient.prompt()
                    .user(PROMPT.formatted(question))
                    .call()
                    .entity(IntentDecision.class);
            if (d == null || d.intent() == null) {
                return IntentDecision.fallback();
            }
            double clamped = Math.max(0.0, Math.min(1.0, d.confidence() == null ? 0.0 : d.confidence()));
            return new IntentDecision(d.intent(), clamped);
        } catch (Exception e) {
            log.warn("intent classify failed, fallback to OTHER: {}", e.getMessage());
            return IntentDecision.fallback();
        }
    }
}
