package com.finders.common.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "LoginResponse", description = "로그인 성공 토큰 또는 정지 계정의 탈퇴 안내 정보입니다.")
public record LoginResponse(
        @Schema(description = "API 접근용 Access Token (수명: 짧음)")
        String accessToken,

        @Schema(description = "Access Token 재발급용 Refresh Token (수명: 김)")
        String refreshToken,
        Long userId,
        String role,
        boolean admin,
        @Schema(description = "이용 정지 여부. true이면 로그인 토큰 없이 탈퇴 전용 토큰만 반환")
        boolean suspended,
        @Schema(description = "정지 계정의 탈퇴 전용 토큰 (5분). 탈퇴 API에서만 사용 가능")
        String withdrawalToken
) {
    public LoginResponse(String accessToken, String refreshToken, Long userId, String role, boolean admin) {
        this(accessToken, refreshToken, userId, role, admin, false, null);
    }

    public LoginResponse(String accessToken, String refreshToken) {
        this(accessToken, refreshToken, null, null, false);
    }
}
