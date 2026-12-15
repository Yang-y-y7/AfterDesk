package com.afterdesk.modules.conversation.domain;

import java.util.EnumMap;
import java.util.Map;

/**
 * 会话状态机（PRD D17/D24）：纯函数转移表，4 状态 × 6 事件 = 24 组合。
 *
 * 三值语义：MOVED(携带目标态) / UNCHANGED（幂等无操作）/ 非法组合抛
 * {@link IllegalConversationTransitionException}（仅 REJECTED 抛异常）。
 *
 * 存量行为的映射依据（四轮审查定版）：
 *  - 排队中关会话 / 坐席关任意态会话 = SESSION_CLOSED 可达 CLOSED（close 方法现状无状态守卫）
 *  - 已结束会话再转人工 = CLOSED→WAITING（requestHuman 现状只挡 AGENT）
 *  - 重复转人工 = WAITING→WAITING 自环（重新排队、更新优先级）
 *  - 幂等组 5：CLOSED+SESSION_CLOSED（close 幂等返回）、AGENT+TRANSFER_REQUESTED
 *    （requestHuman 返回 0）、AI/WAITING/AGENT+SESSION_REOPENED（reopen 原样返回）
 */
public final class ConversationTransition {

    private ConversationTransition() {
    }

    /** 转移结果三值：MOVED 携带目标态；UNCHANGED 表示幂等无操作 */
    public record TransitionResult(Outcome outcome, ConversationState target) {

        public enum Outcome {
            MOVED, UNCHANGED
        }

        public static TransitionResult moved(ConversationState target) {
            return new TransitionResult(Outcome.MOVED, target);
        }

        public static TransitionResult unchanged() {
            return new TransitionResult(Outcome.UNCHANGED, null);
        }
    }

    /** 非法组合（24 组合中 9 组真非法）抛出；调用方（api 层）翻译为 409 冲突 */
    public static class IllegalConversationTransitionException extends IllegalStateException {
        public IllegalConversationTransitionException(ConversationState current, ConversationEvent event) {
            super("会话状态 " + current + " 不允许事件 " + event);
        }
    }

    /** 合法边：state + event → target（10 条） */
    private static final Map<TransitionKey, ConversationState> MOVES = Map.ofEntries(
            Map.entry(new TransitionKey(ConversationState.AI, ConversationEvent.TRANSFER_REQUESTED), ConversationState.WAITING),
            Map.entry(new TransitionKey(ConversationState.WAITING, ConversationEvent.TRANSFER_REQUESTED), ConversationState.WAITING),
            Map.entry(new TransitionKey(ConversationState.WAITING, ConversationEvent.QUEUE_CANCELLED), ConversationState.AI),
            Map.entry(new TransitionKey(ConversationState.WAITING, ConversationEvent.AGENT_JOINED), ConversationState.AGENT),
            Map.entry(new TransitionKey(ConversationState.AGENT, ConversationEvent.USER_ENDED), ConversationState.AI),
            Map.entry(new TransitionKey(ConversationState.AI, ConversationEvent.SESSION_CLOSED), ConversationState.CLOSED),
            Map.entry(new TransitionKey(ConversationState.WAITING, ConversationEvent.SESSION_CLOSED), ConversationState.CLOSED),
            Map.entry(new TransitionKey(ConversationState.AGENT, ConversationEvent.SESSION_CLOSED), ConversationState.CLOSED),
            Map.entry(new TransitionKey(ConversationState.CLOSED, ConversationEvent.TRANSFER_REQUESTED), ConversationState.WAITING),
            Map.entry(new TransitionKey(ConversationState.CLOSED, ConversationEvent.SESSION_REOPENED), ConversationState.AI));

    /** 幂等组：state + event → UNCHANGED（5 组，存量静默无操作） */
    private static final Map<TransitionKey, ConversationState> IDEMPOTENT = Map.of(
            new TransitionKey(ConversationState.CLOSED, ConversationEvent.SESSION_CLOSED), ConversationState.CLOSED,
            new TransitionKey(ConversationState.AGENT, ConversationEvent.TRANSFER_REQUESTED), ConversationState.AGENT,
            new TransitionKey(ConversationState.AI, ConversationEvent.SESSION_REOPENED), ConversationState.AI,
            new TransitionKey(ConversationState.WAITING, ConversationEvent.SESSION_REOPENED), ConversationState.WAITING,
            new TransitionKey(ConversationState.AGENT, ConversationEvent.SESSION_REOPENED), ConversationState.AGENT);

    /**
     * 纯函数：按转移表计算下一个状态。10 条合法边返回 MOVED，5 组幂等返回 UNCHANGED，
     * 其余 9 组非法组合抛 {@link IllegalConversationTransitionException}。
     */
    public static TransitionResult transition(ConversationState current, ConversationEvent event) {
        TransitionKey key = new TransitionKey(current, event);
        ConversationState target = MOVES.get(key);
        if (target != null) {
            return TransitionResult.moved(target);
        }
        ConversationState self = IDEMPOTENT.get(key);
        if (self != null) {
            return TransitionResult.unchanged();
        }
        throw new IllegalConversationTransitionException(current, event);
    }

    /**
     * 不抛异常的查询变体：非法组合返回 null，MOVED/UNCHANGED 照常返回。
     * 供存量服务把「合法性 + 目标态」判定收敛到本表（票 05 双事实源收口）——
     * 状态机只管边与目标态，业务化的冲突文案仍由调用方按语境给出。
     */
    public static TransitionResult find(ConversationState current, ConversationEvent event) {
        try {
            return transition(current, event);
        } catch (IllegalConversationTransitionException e) {
            return null;
        }
    }

    /** 组合键：枚举 EnumMap 键对 */
    private record TransitionKey(ConversationState state, ConversationEvent event) {
    }
}
