package com.afterdesk.modules.trade.application;

import com.afterdesk.modules.trade.adapter.persistence.WalletLedger;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 钱包流水对外视图（D12）：api 层经它读取流水字段，不触碰 adapter 持久化实体（R2）。
 * 字段与 {@link WalletLedger} 逐一对齐，保证迁移前后接口 JSON 逐字段一致。
 */
@Data
public class WalletLedgerVO {

    private Long id;
    private Long userId;
    private String changeType;
    private BigDecimal amount;
    private BigDecimal balanceAfter;
    private String bizNo;
    private String remark;
    private LocalDateTime createdAt;

    /** 实体 → 视图映射 */
    public static WalletLedgerVO of(WalletLedger l) {
        WalletLedgerVO vo = new WalletLedgerVO();
        vo.setId(l.getId());
        vo.setUserId(l.getUserId());
        vo.setChangeType(l.getChangeType());
        vo.setAmount(l.getAmount());
        vo.setBalanceAfter(l.getBalanceAfter());
        vo.setBizNo(l.getBizNo());
        vo.setRemark(l.getRemark());
        vo.setCreatedAt(l.getCreatedAt());
        return vo;
    }
}
