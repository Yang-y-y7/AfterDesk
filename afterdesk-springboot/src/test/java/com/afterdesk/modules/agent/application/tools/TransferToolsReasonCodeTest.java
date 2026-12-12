package com.afterdesk.modules.agent.application.tools;

import com.afterdesk.modules.agent.application.IntentDecision;
import com.afterdesk.modules.agent.application.IntentLabel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * D20 / ticket #13a：转人工原因分类由意图结果映射，模型只保留 escalate 布尔。
 * 本票只落地数据与工具参数（shadow 不驱动图路由），13b 再把 PRIORITY key 换为 IntentLabel。
 */
class TransferToolsReasonCodeTest {

    private static IntentDecision decision(IntentLabel label) {
        return new IntentDecision(label, 0.9);
    }

    @Test
    void escalateAlwaysWins() {
        assertEquals("COMPLAINT", TransferTools.resolveReasonCode(decision(IntentLabel.CHITCHAT), true),
                "安抚后仍情绪激动 → COMPLAINT=100，不能被低优先级意图静默降级");
    }

    @Test
    void reasonCodeComesFromIntentNotModel() {
        assertEquals("COMPLAINT", TransferTools.resolveReasonCode(decision(IntentLabel.COMPLAINT), false));
        assertEquals("COMPLAINT", TransferTools.resolveReasonCode(decision(IntentLabel.REQUEST_HUMAN), false));
        assertEquals("REFUND", TransferTools.resolveReasonCode(decision(IntentLabel.REFUND_RETURN), false));
        assertEquals("REFUND", TransferTools.resolveReasonCode(decision(IntentLabel.AFTER_SALE), false));
        assertEquals("POLICY", TransferTools.resolveReasonCode(decision(IntentLabel.PRODUCT_CONSULT), false));
        assertEquals("OTHER", TransferTools.resolveReasonCode(decision(IntentLabel.LOGISTICS), false));
        assertEquals("OTHER", TransferTools.resolveReasonCode(decision(IntentLabel.ORDER_QUERY), false));
    }

    @Test
    void noDecisionFallsBackToOther() {
        assertEquals("OTHER", TransferTools.resolveReasonCode(null, false));
        assertEquals("OTHER", TransferTools.resolveReasonCode(null, null));
    }

    @Test
    void priorityMappingMatchesD20() {
        assertEquals(100, IntentLabel.COMPLAINT.priority());
        assertEquals(90, IntentLabel.REQUEST_HUMAN.priority());
        assertEquals(50, IntentLabel.REFUND_RETURN.priority());
        assertEquals(50, IntentLabel.AFTER_SALE.priority());
        assertEquals(30, IntentLabel.PRODUCT_CONSULT.priority());
        assertEquals(10, IntentLabel.LOGISTICS.priority());
        assertEquals(10, IntentLabel.OTHER.priority());
    }
}
