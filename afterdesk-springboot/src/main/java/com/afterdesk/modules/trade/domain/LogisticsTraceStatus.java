package com.afterdesk.modules.trade.domain;

/**
 * 物流轨迹状态（ticket #08 / LogisticsTraceStatus 常量化）：
 * logistics_trace.status 的数字与语义对应，持久化沿用 {@link #code()}。
 */
public enum LogisticsTraceStatus {

    /** 商家已发货，等待揽收 */
    SHIPPED(1, "已发货");

    private final int code;
    private final String label;

    LogisticsTraceStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int code() {
        return code;
    }

    public String label() {
        return label;
    }
}
