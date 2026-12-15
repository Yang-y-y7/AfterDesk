package com.afterdesk.modules.agent.application;

/**
 * 意图九类（PRD T8.1 / D13 / ticket #13a）。
 * tier()：九类→五档映射（D13）；priority()：转人工优先级映射（D20）——
 * 二者自 #13a 起作为数据落地，shadow 期只打日志/审计，不驱动路由；
 * #13b 图路由与优先级表切换直接消费本枚举。
 */
public enum IntentLabel {

    LOGISTICS(AgentTier.BUSINESS, 10, "OTHER"),
    ORDER_QUERY(AgentTier.BUSINESS, 10, "OTHER"),
    REFUND_RETURN(AgentTier.REFUND, 50, "REFUND"),
    AFTER_SALE(AgentTier.REFUND, 50, "REFUND"),
    COMPLAINT(AgentTier.HUMAN, 100, "COMPLAINT"),
    // 按钮转人工固定按本档 90 排队（票 05a：TransferService.REQUEST_HUMAN_PRIORITY 与本值同源）
    REQUEST_HUMAN(AgentTier.HUMAN, 90, "COMPLAINT"),
    PRODUCT_CONSULT(AgentTier.KNOWLEDGE, 30, "POLICY"),
    CHITCHAT(AgentTier.SCRIPT, 10, "OTHER"),
    OTHER(AgentTier.SCRIPT, 10, "OTHER");

    private final AgentTier tier;
    private final int priority;
    private final String reasonCode;

    IntentLabel(AgentTier tier, int priority, String reasonCode) {
        this.tier = tier;
        this.priority = priority;
        this.reasonCode = reasonCode;
    }

    /** 九类→五档（D13） */
    public AgentTier tier() {
        return tier;
    }

    /** 转人工优先级（D20：投诉 100 / 人工 90 / 退款退货+售后 50 / 商品咨询 30 / 其余 10；EMOTION 移出由 escalate 表达） */
    public int priority() {
        return priority;
    }

    /** D20：reasonCode 由意图分类结果映射，模型不再自由填（EMOTION 移出）；priority() 为转人工排队的唯一档位事实源（票 05a 双事实源合一）。 */
    public String reasonCode() {
        return reasonCode;
    }
}
