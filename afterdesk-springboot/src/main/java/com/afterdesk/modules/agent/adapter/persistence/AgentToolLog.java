package com.afterdesk.modules.agent.adapter.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工具调用审计（agent_tool_log，表已建于 sql/init.sql——T5.3 只接线 + 补 trace_id 列）。
 * message_id 串联工具调用与具体 AI 答复（答复落库后由审计回填器补齐写入）。
 */
@Data
@TableName("agent_tool_log")
public class AgentToolLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sessionId;
    private Long messageId;
    private String toolName;
    private String arguments;
    private String result;
    private Boolean success;
    private Integer costMs;
    private String traceId;
    private LocalDateTime createdAt;
}
