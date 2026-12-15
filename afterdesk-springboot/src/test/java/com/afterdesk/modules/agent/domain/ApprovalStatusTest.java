package com.afterdesk.modules.agent.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 审批单状态机守卫单测（PRD T4.2 / ticket #09）：target(action, from) 的合法/非法判定。
 * 期望来自 ApprovalStatus 规则的独立事实核对——只有 PENDING 可被裁决，三个裁决各归其态。
 */
class ApprovalStatusTest {

    @Test
    void legalAdjudicationsReturnTarget() {
        assertThat(ApprovalStatus.target("APPROVE", ApprovalStatus.PENDING)).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(ApprovalStatus.target("REJECT", ApprovalStatus.PENDING)).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(ApprovalStatus.target("EXPIRE", ApprovalStatus.PENDING)).isEqualTo(ApprovalStatus.EXPIRED);
    }

    @Test
    void adjudicatingNonPendingThrows() {
        // 三个终态都不能再被任何动作裁决（并发抢位的另一半防线在 claim 的 CAS）
        for (String from : new String[]{ApprovalStatus.APPROVED, ApprovalStatus.REJECTED, ApprovalStatus.EXPIRED}) {
            assertThatThrownBy(() -> ApprovalStatus.target("APPROVE", from))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(from);
            assertThatThrownBy(() -> ApprovalStatus.target("REJECT", from))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> ApprovalStatus.target("EXPIRE", from))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void unknownActionThrows() {
        assertThatThrownBy(() -> ApprovalStatus.target("DELAY", ApprovalStatus.PENDING))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DELAY");
    }

    @Test
    void terminalCoversAllNonPendingStates() {
        assertThat(ApprovalStatus.TERMINAL).containsExactlyInAnyOrder(
                ApprovalStatus.APPROVED, ApprovalStatus.REJECTED, ApprovalStatus.EXPIRED);
        for (String s : ApprovalStatus.TERMINAL) {
            assertThat(ApprovalStatus.label(s)).isNotEqualTo(s);
        }
    }
}
