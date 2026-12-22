package com.afterdesk.modules.identity;

import com.afterdesk.modules.identity.adapter.persistence.SysUser;
import com.afterdesk.modules.identity.api.UserAdminController;
import com.afterdesk.modules.identity.api.UserResponse;
import com.afterdesk.modules.identity.application.IdentityAssembler;
import com.afterdesk.modules.identity.application.UserAdminService;
import com.afterdesk.platform.api.PageResult;
import com.afterdesk.platform.api.Result;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * identity DTO 迁 api 改名（票 05）：实体→UserResponse 映射逐字段对齐；
 * 用户管理分页直接返回 UserResponse 分页，Controller 不再做实体映射。
 */
class IdentityDtoMigrationTest {

    @Test
    void assemblerMapsUserEntityToResponse() {
        LocalDateTime loginAt = LocalDateTime.of(2026, 12, 22, 12, 0);
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 1, 9, 30);
        SysUser user = new SysUser();
        user.setId(7L);
        user.setUsername("zhangwei");
        user.setNickname("张伟");
        user.setRole("USER");
        user.setPhone("13800000000");
        user.setStatus(1);
        user.setAgentStatus("OFFLINE");
        user.setMaxConcurrent(5);
        user.setLastLoginAt(loginAt);
        user.setCreatedAt(createdAt);

        UserResponse response = IdentityAssembler.user(user);

        assertThat(response.getId()).isEqualTo(7L);
        assertThat(response.getUsername()).isEqualTo("zhangwei");
        assertThat(response.getNickname()).isEqualTo("张伟");
        assertThat(response.getRole()).isEqualTo("USER");
        assertThat(response.getPhone()).isEqualTo("13800000000");
        assertThat(response.getStatus()).isEqualTo(1);
        assertThat(response.getAgentStatus()).isEqualTo("OFFLINE");
        assertThat(response.getMaxConcurrent()).isEqualTo(5);
        assertThat(response.getLastLoginAt()).isEqualTo(loginAt);
        assertThat(response.getCreatedAt()).isEqualTo(createdAt);
    }

    @Test
    void adminListReturnsResponsePageWithoutEntityMapping() {
        UserAdminService service = Mockito.mock(UserAdminService.class);
        UserAdminController controller = new UserAdminController(service);
        UserResponse response = UserResponse.builder()
                .id(2L).username("lijing").nickname("李静").role("AGENT").status(1).build();
        Page<UserResponse> page = new Page<>(1, 10);
        page.setTotal(1);
        page.setRecords(List.of(response));
        when(service.list(null, null, 1, 10)).thenReturn(page);

        Result<PageResult<UserResponse>> result = controller.list(null, null, 1, 10);

        assertThat(result.getCode()).isZero();
        assertThat(result.getData().total()).isEqualTo(1);
        assertThat(result.getData().records()).containsExactly(response);
    }
}
