package com.afterdesk.modules.trade.api;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 钱包流水响应（票 07b）：api 层直接持有对外字段，字段名与 JSON 键保持原 WalletLedgerVO 不变，
 * 纯数据不含持久化实体（R2）。
 */
@Data
public class WalletLedgerResponse {

    private Long id;
    private Long userId;
    private String changeType;
    private BigDecimal amount;
    private BigDecimal balanceAfter;
    private String bizNo;
    private String remark;
    private LocalDateTime createdAt;
}
