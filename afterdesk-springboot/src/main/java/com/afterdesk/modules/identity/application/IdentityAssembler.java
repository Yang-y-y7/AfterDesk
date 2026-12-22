package com.afterdesk.modules.identity.application;

import com.afterdesk.modules.identity.adapter.persistence.SysUser;
import com.afterdesk.modules.identity.api.UserResponse;

/**
 * 身份域实体→响应映射器（票 05）：无状态 final 工具类，避免 api 包直接依赖持久化实体（R2）。
 */
public final class IdentityAssembler {

    private IdentityAssembler() {
    }

    /** 用户实体 → 用户响应（字段逐一对齐，JSON 键不变） */
    public static UserResponse user(SysUser u) {
        return UserResponse.builder()
                .id(u.getId())
                .username(u.getUsername())
                .nickname(u.getNickname())
                .role(u.getRole())
                .phone(u.getPhone())
                .status(u.getStatus())
                .agentStatus(u.getAgentStatus())
                .maxConcurrent(u.getMaxConcurrent())
                .lastLoginAt(u.getLastLoginAt())
                .createdAt(u.getCreatedAt())
                .build();
    }
}
