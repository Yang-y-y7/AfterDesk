package com.afterdesk.modules.aftersale.application;

import com.afterdesk.modules.aftersale.adapter.persistence.AfterSaleTicketLog;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工单流转日志对外视图（D12）：api 层经它读取日志字段，不触碰 adapter 持久化实体（R2）。
 * 字段与 {@link AfterSaleTicketLog} 逐一对齐，保证迁移前后接口 JSON 逐字段一致。
 */
@Data
public class TicketLogVO {

    private Long id;
    private Long ticketId;
    private String fromStatus;
    private String toStatus;
    private String action;
    private Long operatorId;
    private String operatorRole;
    private String remark;
    private LocalDateTime createdAt;

    /** 实体 → 视图映射 */
    public static TicketLogVO of(AfterSaleTicketLog l) {
        TicketLogVO vo = new TicketLogVO();
        vo.setId(l.getId());
        vo.setTicketId(l.getTicketId());
        vo.setFromStatus(l.getFromStatus());
        vo.setToStatus(l.getToStatus());
        vo.setAction(l.getAction());
        vo.setOperatorId(l.getOperatorId());
        vo.setOperatorRole(l.getOperatorRole());
        vo.setRemark(l.getRemark());
        vo.setCreatedAt(l.getCreatedAt());
        return vo;
    }
}
