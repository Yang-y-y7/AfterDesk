package com.afterdesk.modules.agent.application.tools;

import com.afterdesk.modules.agent.application.IntentDecision;
import com.afterdesk.modules.agent.application.IntentLabel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * D20 / ticket #13b：转人工优先级不再来自模型填写的字符串码——
 * escalate 升级 > 意图分类结果 > 「其他」兜底；排队档位由 IntentLabel.priority()
 * 提供（票 05a：TransferService.PRIORITY 删除，双事实源合一）。
 */
class TransferToolsReasonCodeTest {

    private static IntentDecision decision(IntentLabel label) {
        return new IntentDecision(label, 0.9);
    }

    @Test
    void escalateAlwaysWins() {
        assertEquals(IntentLabel.COMPLAINT, TransferTools.resolveIntent(decision(IntentLabel.CHITCHAT), true),
                "安抚后仍情绪激动 → 升 COMPLAINT=100，不能被低优先级意图静默降级");
    }

    @Test
    void intentComesFromClassifierNotModel() {
        // resolveIntent 原样传递意图（排队档位由 IntentLabel.priority() 提供），模型无字符串码可填
        assertEquals(IntentLabel.COMPLAINT, TransferTools.resolveIntent(decision(IntentLabel.COMPLAINT), false));
        assertEquals(IntentLabel.REQUEST_HUMAN, TransferTools.resolveIntent(decision(IntentLabel.REQUEST_HUMAN), false));
        assertEquals(IntentLabel.REFUND_RETURN, TransferTools.resolveIntent(decision(IntentLabel.REFUND_RETURN), false));
        assertEquals(IntentLabel.AFTER_SALE, TransferTools.resolveIntent(decision(IntentLabel.AFTER_SALE), false));
        assertEquals(IntentLabel.LOGISTICS, TransferTools.resolveIntent(decision(IntentLabel.LOGISTICS), false));
        assertEquals(IntentLabel.CHITCHAT, TransferTools.resolveIntent(decision(IntentLabel.CHITCHAT), false));
    }

    @Test
    void noDecisionFallsBackToOther() {
        assertEquals(IntentLabel.OTHER, TransferTools.resolveIntent(null, false));
        assertEquals(IntentLabel.OTHER, TransferTools.resolveIntent(null, null));
    }

    @Test
    void priorityMappingMatchesD20() {
        // 票 05a：TransferService.PRIORITY 删除，IntentLabel.priority() 是唯一事实源（D20 九类全覆盖）
        assertEquals(100, IntentLabel.COMPLAINT.priority());
        assertEquals(90, IntentLabel.REQUEST_HUMAN.priority());
        assertEquals(50, IntentLabel.REFUND_RETURN.priority());
        assertEquals(50, IntentLabel.AFTER_SALE.priority());
        assertEquals(30, IntentLabel.PRODUCT_CONSULT.priority());
        assertEquals(10, IntentLabel.LOGISTICS.priority());
        assertEquals(10, IntentLabel.ORDER_QUERY.priority());
        assertEquals(10, IntentLabel.CHITCHAT.priority());
        assertEquals(10, IntentLabel.OTHER.priority());
    }
}
