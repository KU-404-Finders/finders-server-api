package com.finders.common.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "LoginResponse", description = "로그인 성공 시 반환되는 토큰 정보입니다.")
public record LoginResponse(
        @Schema(description = "API 접근용 Access Token (수명: 짧음)")
        String accessToken,

        @Schema(description = "Access Token 재발급용 Refresh Token (수명: 김)")
        String refreshToken,
        Long userId,
        String role,
        boolean admin
) {
    public LoginResponse(String accessToken, String refreshToken) {
        this(accessToken, refreshToken, null, null, false);
    }
}
