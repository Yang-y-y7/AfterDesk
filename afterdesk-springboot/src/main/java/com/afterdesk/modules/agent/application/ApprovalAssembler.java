package com.afterdesk.modules.agent.application;

import com.afterdesk.modules.agent.adapter.persistence.ChatApproval;
import com.afterdesk.modules.agent.api.ApprovalResponse;

/**
 * 智能体域实体→响应装配（票 10）：api 响应不持有持久化实体（R2），
 * 审批单映射集中在本无状态工具类，字段与原 ApprovalVO.of 逐一对齐。
 */
public final class ApprovalAssembler {

    private ApprovalAssembler() {
    }

    /**
     * 审批单实体转响应。
     *
     * @param a 审批单持久化实体
     * @return 审批单响应
     */
    public static ApprovalResponse approval(ChatApproval a) {
        return ApprovalResponse.builder()
                .approvalNo(a.getApprovalNo())
                .sessionId(a.getSessionId())
                .status(a.getStatus())
                .toolName(a.getToolName())
                .toolArgs(a.getToolArgs())
                .expireAt(a.getExpireAt())
                .build();
    }
}
