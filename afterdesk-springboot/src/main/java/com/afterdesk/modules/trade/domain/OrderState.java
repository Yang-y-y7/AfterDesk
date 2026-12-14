package com.afterdesk.modules.trade.domain;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 订单状态机（ticket #08 / PRD T3.1）：order_main.status 的 0–6 数字与语义一一对应，
 * 持久化沿用 {@link #code()}，不做列迁移。
 *
 * 守卫边界（R15 纪律）：本枚举只表达「哪些状态允许哪种流转」的合法性判断；
 * 跨行抢占（CAS 条件更新）由 adapter 层按影响行数判定，domain 不做并发控制。
 *
 * 售后还原的时间反推（restoreAfterSale）：由 {@link #restoreTarget} 在守卫层表达，
 * 不再写 SQL CASE 字符串。
 */
public enum OrderState {

    PENDING_PAYMENT(0, "待付款"),
    PAID(1, "待发货"),
    SHIPPED(2, "已发货"),
    COMPLETED(3, "已完成"),
    CANCELLED(4, "已取消"),
    IN_AFTER_SALE(5, "售后中"),
    REFUNDED(6, "已退款");

    private final int code;
    private final String label;

    OrderState(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int code() {
        return code;
    }

    public String label() {
        return label;
    }

    /** 数字转枚举；越界返回 null（调用方决定如何提示，与原「未知」文案兼容） */
    public static OrderState fromCode(Integer code) {
        if (code == null) return null;
        for (OrderState s : values()) {
            if (s.code == code) return s;
        }
        return null;
    }

    /** 数字转中文名；越界返回「未知」（与原 STATUS_NAMES 数组行为一致） */
    public static String label(Integer code) {
        OrderState s = fromCode(code);
        return s == null ? "未知" : s.label;
    }

    /** 可发起取消的守卫集：待付款/待发货/已取消（已取消再点走 CAS 落败的冲突路径，与存量行为一致） */
    public static final Set<OrderState> CANCEL_ELIGIBLE = Set.of(PENDING_PAYMENT, PAID, CANCELLED);

    /** 取消 CAS 的目标前提集：只有这两个状态能真正改成「已取消」（库存回补/退款以它为闸） */
    public static final Set<OrderState> CANCEL_CAS = Set.of(PENDING_PAYMENT, PAID);

    /** 可进售后的状态集：待发货/已发货/已完成（工单审批通过后由 markAfterSale 收编） */
    public static final Set<OrderState> AFTER_SALE_ELIGIBLE = Set.of(PAID, SHIPPED, COMPLETED);

    /** 支付 CAS 的前提：只有待付款能改成已付款（双击支付/并发支付只有一次成功） */
    public static final Set<OrderState> PAYMENT_CAS = Set.of(PENDING_PAYMENT);

    /** 取消守卫 */
    public boolean cancellable() {
        return CANCEL_ELIGIBLE.contains(this);
    }

    /** 取消的库存/退款动作是否该执行：只有已付款的取消要原路退款（未付款单不涉及钱） */
    public boolean refundOnCancel() {
        return this == PAID;
    }

    /** 收货守卫：只有已发货可以确认收货（售后中/已退款由调用方给出更具体的文案） */
    public boolean receivable() {
        return this == SHIPPED;
    }

    /** 发货守卫：只有待发货（已付款）可以发货 */
    public boolean shippable() {
        return this == PAID;
    }

    /** 售后资格：工单能否把订单带进「售后中」 */
    public boolean eligibleForAfterSale() {
        return AFTER_SALE_ELIGIBLE.contains(this);
    }

    /**
     * 售后还原目标：收货时间有值 → 已完成；只有发货时间 → 已发货；都没有 → 待发货。
     * 售后中订单不会再被发货/收货，读到的快照与 CAS 更新（eq status=5）之间没有变化窗口。
     */
    public static OrderState restoreTarget(LocalDateTime receiveTime, LocalDateTime shipTime) {
        if (receiveTime != null) return COMPLETED;
        if (shipTime != null) return SHIPPED;
        return PAID;
    }
}
