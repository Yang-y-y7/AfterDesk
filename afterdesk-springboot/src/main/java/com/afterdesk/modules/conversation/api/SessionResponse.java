package com.afterdesk.modules.conversation.api;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话列表响应（票 09）：字段名与 JSON 键保持原 SessionVO 不变，纯数据不含持久化实体。
 */
@Data
@Builder
public class SessionResponse {
    private Long id;
    private String sessionNo;
    private String status;
    private String lastMessage;
    private LocalDateTime lastMessageAt;
    private Integer unreadForAgent;
    private String transferReason;
    private Integer priority;
}
