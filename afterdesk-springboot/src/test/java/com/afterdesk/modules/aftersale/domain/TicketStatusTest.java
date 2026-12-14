package com.afterdesk.modules.aftersale.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 工单状态机守卫单测（ticket #09）：target(action, from) 的合法/非法判定。
 * 期望来自 TicketStatus.TRANSITIONS 表的独立事实核对——合法流转返回目标态，非法流转抛异常。
 */
class TicketStatusTest {

    @Test
    void legalTransitionsReturnTarget() {
        assertThat(TicketStatus.target("APPROVE", TicketStatus.PENDING)).isEqualTo(TicketStatus.APPROVED);
        assertThat(TicketStatus.target("REJECT", TicketStatus.PENDING)).isEqualTo(TicketStatus.REJECTED);
        assertThat(TicketStatus.target("REFUND", TicketStatus.APPROVED)).isEqualTo(TicketStatus.REFUNDING);
        assertThat(TicketStatus.target("FINISH", TicketStatus.REFUNDING)).isEqualTo(TicketStatus.DONE);
        assertThat(TicketStatus.target("FINISH", TicketStatus.APPROVED)).isEqualTo(TicketStatus.DONE);
        assertThat(TicketStatus.target("CLOSE", TicketStatus.PENDING)).isEqualTo(TicketStatus.CLOSED);
        assertThat(TicketStatus.target("CLOSE", TicketStatus.REFUNDING)).isEqualTo(TicketStatus.CLOSED);
    }

    @Test
    void illegalTransitionsThrowWithStateAndAction() {
        // 已通过的工单不能再拒绝（并发双审的另一半防线在 transit CAS）
        assertThatThrownBy(() -> TicketStatus.target("REJECT", TicketStatus.APPROVED))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APPROVED").hasMessageContaining("REJECT");
        // 已完成的工单不能再退款（资金终态）
        assertThatThrownBy(() -> TicketStatus.target("REFUND", TicketStatus.DONE))
                .isInstanceOf(IllegalStateException.class);
        // 待审工单不能直接进入退款
        assertThatThrownBy(() -> TicketStatus.target("REFUND", TicketStatus.PENDING))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void unknownActionThrows() {
        assertThatThrownBy(() -> TicketStatus.target("DELETE", TicketStatus.PENDING))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DELETE");
    }

    @Test
    void labelsCoverAllStates() {
        for (String s : new String[]{TicketStatus.PENDING, TicketStatus.APPROVED, TicketStatus.REJECTED,
                TicketStatus.REFUNDING, TicketStatus.DONE, TicketStatus.CLOSED}) {
            assertThat(TicketStatus.label(s)).isNotEqualTo(s);
        }
    }
}
