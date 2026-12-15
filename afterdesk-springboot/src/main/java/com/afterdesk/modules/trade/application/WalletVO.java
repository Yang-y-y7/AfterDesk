package com.afterdesk.modules.trade.application;

import com.afterdesk.modules.trade.adapter.persistence.Wallet;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 钱包对外视图（D12）：api 层经它读取钱包字段，不触碰 adapter 持久化实体（R2）。
 * 字段与 {@link Wallet} 逐一对齐，保证迁移前后接口 JSON 逐字段一致。
 */
@Data
public class WalletVO {

    private Long id;
    private Long userId;
    private BigDecimal balance;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 实体 → 视图映射 */
    public static WalletVO of(Wallet w) {
        WalletVO vo = new WalletVO();
        vo.setId(w.getId());
        vo.setUserId(w.getUserId());
        vo.setBalance(w.getBalance());
        vo.setCreatedAt(w.getCreatedAt());
        vo.setUpdatedAt(w.getUpdatedAt());
        return vo;
    }
}
