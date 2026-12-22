package com.afterdesk.modules.aftersale.api;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工单流转日志响应（票 08）：字段名与 JSON 键保持原 TicketLogVO 不变，纯数据不含持久化实体。
 */
@Data
@Builder
public class TicketLogResponse {

    private Long id;
    private Long ticketId;
    private String fromStatus;
    private String toStatus;
    private String action;
    private Long operatorId;
    private String operatorRole;
    private String remark;
    private LocalDateTime createdAt;
}
