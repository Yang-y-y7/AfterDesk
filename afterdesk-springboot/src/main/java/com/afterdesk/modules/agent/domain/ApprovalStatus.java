package com.afterdesk.modules.agent.domain;

import java.util.Set;

/**
 * 审批单状态机（PRD T4.2 / ticket #09）：PENDING 待确认 → APPROVED / REJECTED / EXPIRED 三个终态。
 * 只有 PENDING 可被裁决（守卫 target）；状态值以字符串常量暴露（与 TicketStatus 同风格），
 * 落库、CAS 与 APPROVAL_RESULT 帧统一引用本类，消灭散落的内联字面量。
 */
public final class ApprovalStatus {

    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String EXPIRED = "EXPIRED";

    /** 终态集合：三个裁决态都不可再流转 */
    public static final Set<String> TERMINAL = Set.of(APPROVED, REJECTED, EXPIRED);

    private ApprovalStatus() {}

    /**
     * 守卫：审批单只有 PENDING 可被裁决，非法流转直接抛异常。
     *
     * @param action APPROVE（用户确认）/ REJECT（用户取消）/ EXPIRE（超时过期）
     * @param from   当前状态
     * @return 目标状态
     */
    public static String target(String action, String from) {
        String target = switch (action) {
            case "APPROVE" -> APPROVED;
            case "REJECT" -> REJECTED;
            case "EXPIRE" -> EXPIRED;
            default -> throw new IllegalArgumentException("未知审批动作：" + action);
        };
        // 非法流转（已裁决/已过期再操作）抛异常；并发抢位的防线在 claim 的 CAS 条件更新
        if (!PENDING.equals(from)) {
            throw new IllegalStateException("审批单当前状态 " + from + " 不能执行 " + action);
        }
        return target;
    }

    /** 中文文案（APPROVAL_RESULT 帧与管理页提示用） */
    public static String label(String status) {
        return switch (status) {
            case PENDING -> "待确认";
            case APPROVED -> "已通过";
            case REJECTED -> "已拒绝";
            case EXPIRED -> "已过期";
            default -> status;
        };
    }
}
