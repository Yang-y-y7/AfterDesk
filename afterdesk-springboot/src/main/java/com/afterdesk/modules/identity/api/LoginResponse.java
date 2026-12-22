package com.afterdesk.modules.identity.api;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class LoginResponse {

    private String token;

    private String refreshToken;

    private Long expiresIn;
    private Long userId;
    private String username;
    private String nickname;
    private String role;
}
