package com.afterdesk.modules.identity.api;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户管理响应（票 05）：字段与 JSON 键保持原用户视图不变，纯数据不含持久化实体。
 */
@Data
@Builder
public class UserResponse {
    private Long id;
    private String username;
    private String nickname;
    private String role;
    private String phone;
    private Integer status;
    private String agentStatus;
    private Integer maxConcurrent;
    private LocalDateTime lastLoginAt;
    private LocalDateTime createdAt;
}
