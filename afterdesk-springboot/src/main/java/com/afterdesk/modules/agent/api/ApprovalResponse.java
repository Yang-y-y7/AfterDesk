package com.afterdesk.modules.agent.api;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审批单响应（票 10，HITL）：api 层直接读取审批单字段，不触碰 adapter 持久化实体（R2）；
 * 字段与原 ApprovalVO 一致，覆盖审批卡恢复与详情接口的全部前端消费。
 */
@Data
@Builder
public class ApprovalResponse {
    private String approvalNo;
    private Long sessionId;
    /** PENDING/APPROVED/REJECTED/EXPIRED（语义见 ApprovalStatus） */
    private String status;
    private String toolName;
    private String toolArgs;
    private LocalDateTime expireAt;
}
