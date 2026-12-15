package com.afterdesk.modules.agent.adapter.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审批单：一次工具调用的待确认记录（工具名、参数、状态、过期时间）。
 * 放 adapter/persistence：@TableName 是 MyBatis-Plus 注解，domain 层须保持无框架依赖（R1）；
 * 票 06 承诺的「mapper 与实体下沉 adapter」随 #09 处置收口。
 */
@Data
@TableName("chat_approval")
public class ChatApproval {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String approvalNo;
    private Long sessionId;
    private Long userId;
    private String toolName;

    private String toolArgs;

    private String status;
    private LocalDateTime expireAt;
    private LocalDateTime decidedAt;
    private String result;
    private LocalDateTime createdAt;
}
