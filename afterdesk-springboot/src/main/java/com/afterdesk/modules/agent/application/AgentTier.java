package com.afterdesk.modules.agent.application;

/**
 * 意图五档（PRD T8.1 / D13 / ticket #13a）：图路由的目标档位。
 * #13a 只做映射数据落地（shadow 观察不驱动路由）；#13b StateGraph 按本枚举分发。
 */
public enum AgentTier {
    /** 业务档：物流 + 订单查询 */
    BUSINESS,
    /** 退款档：退款退货 + 售后（换货/保修） */
    REFUND,
    /** 转人工档：投诉 + 人工 */
    HUMAN,
    /** 脚本档：闲聊 + 其他（零模型固定话术） */
    SCRIPT,
    /** 知识档：商品咨询（RAG 为主，商品查询工具兜底） */
    KNOWLEDGE
}
