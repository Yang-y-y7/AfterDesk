package com.afterdesk.modules.trade.api;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 钱包响应（票 07b）：api 层直接持有对外字段，字段名与 JSON 键保持原 WalletVO 不变，
 * 纯数据不含持久化实体（R2）。
 */
@Data
public class WalletResponse {

    private Long id;
    private Long userId;
    private BigDecimal balance;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
