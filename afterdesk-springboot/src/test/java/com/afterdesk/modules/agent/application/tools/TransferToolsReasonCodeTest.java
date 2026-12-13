package com.afterdesk.modules.agent.application.tools;

import com.afterdesk.modules.agent.application.IntentDecision;
import com.afterdesk.modules.agent.application.IntentLabel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * D20 / ticket #13b：转人工优先级不再来自模型填写的字符串码——
 * escalate 升级 > 意图分类结果 > 「其他」兜底；排队档位由 TransferService 按
 * IntentLabel 查表（投诉 100 / 人工 90 / 售后 50 / 商品咨询 30 / 其余 10）。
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
        // resolveIntent 原样传递意图（排队档位由 PRIORITY 表按意图查），模型无字符串码可填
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
        // TransferService.PRIORITY 已从旧五码字符串换成 IntentLabel key（本票核心改动）
        assertEquals(100, com.afterdesk.chat.transfer.TransferService.PRIORITY.get(IntentLabel.COMPLAINT));
        assertEquals(90, com.afterdesk.chat.transfer.TransferService.PRIORITY.get(IntentLabel.REQUEST_HUMAN));
        assertEquals(50, com.afterdesk.chat.transfer.TransferService.PRIORITY.get(IntentLabel.REFUND_RETURN));
        assertEquals(50, com.afterdesk.chat.transfer.TransferService.PRIORITY.get(IntentLabel.AFTER_SALE));
        assertEquals(30, com.afterdesk.chat.transfer.TransferService.PRIORITY.get(IntentLabel.PRODUCT_CONSULT));
        assertEquals(10, com.afterdesk.chat.transfer.TransferService.PRIORITY.get(IntentLabel.LOGISTICS));
        assertEquals(10, com.afterdesk.chat.transfer.TransferService.PRIORITY.get(IntentLabel.OTHER));
        // 意图自身的 priority() 与服务端优先级表同源（D20）
        assertEquals(100, IntentLabel.COMPLAINT.priority());
        assertEquals(90, IntentLabel.REQUEST_HUMAN.priority());
    }
}
