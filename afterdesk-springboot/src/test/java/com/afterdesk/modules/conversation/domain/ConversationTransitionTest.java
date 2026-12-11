package com.afterdesk.modules.conversation.domain;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 会话状态机 24 组合穷举（ticket #05 / PRD D24 三值语义）。
 *
 * 期望表是独立事实源（known-good literal，来自四轮审查定版），与实现解耦：
 *  - 合法边 10（MOVED）：AI→WAITING；WAITING→WAITING（自环，重复转人工=重新排队）；
 *    WAITING→AI；WAITING→AGENT；AGENT→AI；AI→CLOSED；WAITING→CLOSED；
 *    AGENT→CLOSED；CLOSED→WAITING；CLOSED→AI
 *  - 幂等组 5（UNCHANGED）：CLOSED+SESSION_CLOSED；AGENT+TRANSFER_REQUESTED；
 *    AI/WAITING/AGENT+SESSION_REOPENED
 *  - 其余 9 组（REJECTED）：抛 domain 异常
 */
class ConversationTransitionTest {

    /** 独立事实源：合法边（state+event → target），与实现内的表互为对照 */
    private static final Map<String, ConversationState> LEGAL_MOVES = Map.ofEntries(
            Map.entry(key(ConversationState.AI, ConversationEvent.TRANSFER_REQUESTED), ConversationState.WAITING),
            Map.entry(key(ConversationState.WAITING, ConversationEvent.TRANSFER_REQUESTED), ConversationState.WAITING),
            Map.entry(key(ConversationState.WAITING, ConversationEvent.QUEUE_CANCELLED), ConversationState.AI),
            Map.entry(key(ConversationState.WAITING, ConversationEvent.AGENT_JOINED), ConversationState.AGENT),
            Map.entry(key(ConversationState.AGENT, ConversationEvent.USER_ENDED), ConversationState.AI),
            Map.entry(key(ConversationState.AI, ConversationEvent.SESSION_CLOSED), ConversationState.CLOSED),
            Map.entry(key(ConversationState.WAITING, ConversationEvent.SESSION_CLOSED), ConversationState.CLOSED),
            Map.entry(key(ConversationState.AGENT, ConversationEvent.SESSION_CLOSED), ConversationState.CLOSED),
            Map.entry(key(ConversationState.CLOSED, ConversationEvent.TRANSFER_REQUESTED), ConversationState.WAITING),
            Map.entry(key(ConversationState.CLOSED, ConversationEvent.SESSION_REOPENED), ConversationState.AI));

    /** 独立事实源：幂等组（UNCHANGED，静默无操作） */
    private static final Set<String> IDEMPOTENT = Set.of(
            key(ConversationState.CLOSED, ConversationEvent.SESSION_CLOSED),
            key(ConversationState.AGENT, ConversationEvent.TRANSFER_REQUESTED),
            key(ConversationState.AI, ConversationEvent.SESSION_REOPENED),
            key(ConversationState.WAITING, ConversationEvent.SESSION_REOPENED),
            key(ConversationState.AGENT, ConversationEvent.SESSION_REOPENED));

    private static String key(ConversationState state, ConversationEvent event) {
        return state + "->" + event;
    }

    @Test
    void allTwentyFourCombinationsFollowTheSpecTable() {
        int moved = 0;
        int unchanged = 0;
        int rejected = 0;

        for (ConversationState state : ConversationState.values()) {
            for (ConversationEvent event : ConversationEvent.values()) {
                String key = key(state, event);
                if (LEGAL_MOVES.containsKey(key)) {
                    ConversationTransition.TransitionResult result =
                            ConversationTransition.transition(state, event);
                    assertThat(result.outcome())
                            .as("%s 应 MOVED", key)
                            .isEqualTo(ConversationTransition.TransitionResult.Outcome.MOVED);
                    assertThat(result.target())
                            .as("%s 的目标态", key)
                            .isEqualTo(LEGAL_MOVES.get(key));
                    moved++;
                } else if (IDEMPOTENT.contains(key)) {
                    ConversationTransition.TransitionResult result =
                            ConversationTransition.transition(state, event);
                    assertThat(result.outcome())
                            .as("%s 应幂等 UNCHANGED", key)
                            .isEqualTo(ConversationTransition.TransitionResult.Outcome.UNCHANGED);
                    unchanged++;
                } else {
                    assertThatThrownBy(() -> ConversationTransition.transition(state, event))
                            .as("%s 应拒绝并抛 domain 异常", key)
                            .isInstanceOf(ConversationTransition.IllegalConversationTransitionException.class);
                    rejected++;
                }
            }
        }

        // 组合计数对账：4 状态 × 6 事件 = 10 MOVED + 5 UNCHANGED + 9 REJECTED = 24
        assertThat(moved).isEqualTo(10);
        assertThat(unchanged).isEqualTo(5);
        assertThat(rejected).isEqualTo(9);
        assertThat(moved + unchanged + rejected).isEqualTo(24);
    }

    @Test
    void sessionClosedCarriesActorAsPayloadNotAsEvent() {
        // 关闭是单事件，操作方由 payload 承载（v1.4 / N2）：两个 close 方法对任何状态都可达 CLOSED
        assertThat(ConversationTransition.transition(ConversationState.WAITING, ConversationEvent.SESSION_CLOSED).target())
                .isEqualTo(ConversationState.CLOSED);
        assertThat(ConversationTransition.transition(ConversationState.AGENT, ConversationEvent.SESSION_CLOSED).target())
                .isEqualTo(ConversationState.CLOSED);
        // 但 AGENT 状态下重复转人工是幂等（现状静默返回 0）
        assertThat(ConversationTransition.transition(ConversationState.AGENT, ConversationEvent.TRANSFER_REQUESTED).outcome())
                .isEqualTo(ConversationTransition.TransitionResult.Outcome.UNCHANGED);
    }
}
