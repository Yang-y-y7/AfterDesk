package com.afterdesk.modules.trade.application;

import com.afterdesk.modules.trade.adapter.persistence.PayRecord;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 支付单对外视图（D12）：api 层经它读取支付单字段，不触碰 adapter 持久化实体（R2）。
 * 字段与 {@link PayRecord} 逐一对齐，保证迁移前后接口 JSON 逐字段一致。
 */
@Data
public class PayRecordVO {

    private Long id;
    private String payNo;
    private String orderNo;
    private Long userId;
    private String channel;
    private BigDecimal amount;
    private String status;
    private LocalDateTime paidAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 实体 → 视图映射 */
    public static PayRecordVO of(PayRecord p) {
        PayRecordVO vo = new PayRecordVO();
        vo.setId(p.getId());
        vo.setPayNo(p.getPayNo());
        vo.setOrderNo(p.getOrderNo());
        vo.setUserId(p.getUserId());
        vo.setChannel(p.getChannel());
        vo.setAmount(p.getAmount());
        vo.setStatus(p.getStatus());
        vo.setPaidAt(p.getPaidAt());
        vo.setCreatedAt(p.getCreatedAt());
        vo.setUpdatedAt(p.getUpdatedAt());
        return vo;
    }
}
