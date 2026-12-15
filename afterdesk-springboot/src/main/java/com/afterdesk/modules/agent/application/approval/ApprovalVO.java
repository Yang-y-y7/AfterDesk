package com.afterdesk.modules.agent.application.approval;

import com.afterdesk.modules.agent.adapter.persistence.ChatApproval;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审批单对外视图（HITL）：api 层经它读取审批单字段，不触碰 adapter 持久化实体（R2）。
 * 字段覆盖审批卡恢复与详情接口的全部前端消费。
 */
@Data
public class ApprovalVO {
    private String approvalNo;
    private Long sessionId;
    /** PENDING/APPROVED/REJECTED/EXPIRED（语义见 ApprovalStatus） */
    private String status;
    private String toolName;
    private String toolArgs;
    private LocalDateTime expireAt;

    /** 实体 → 视图映射 */
    public static ApprovalVO of(ChatApproval a) {
        ApprovalVO vo = new ApprovalVO();
        vo.setApprovalNo(a.getApprovalNo());
        vo.setSessionId(a.getSessionId());
        vo.setStatus(a.getStatus());
        vo.setToolName(a.getToolName());
        vo.setToolArgs(a.getToolArgs());
        vo.setExpireAt(a.getExpireAt());
        return vo;
    }
}
