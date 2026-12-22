package com.afterdesk.modules.conversation.api;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话消息响应（票 09）：字段名与 JSON 键保持原 MessageVO 不变，
 * toolCalls/citations 由装配器把存储的 JSON 文本解析为对象后写入。
 */
@Data
@Builder
public class MessageResponse {
    private Long id;
    private String role;
    private String content;
    private Object toolCalls;
    private Object citations;
    private String clientMsgId;
    private Integer latencyMs;
    private LocalDateTime createdAt;
}
