package com.finders.common.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "비밀번호 변경에만 사용할 수 있는 일회용 토큰. 로그인 토큰과 별개입니다.")
public record PasswordResetVerifyResponse(
        @Schema(description = "메모리에만 보관하고 로그/URL/영구 저장소에 기록하지 않는 불투명 토큰")
        String resetToken,
        @Schema(example = "600", description = "토큰 유효기간(초)")
        long expiresInSeconds
) {
    @Override
    public String toString() {
        return "PasswordResetVerifyResponse[resetToken=REDACTED, expiresInSeconds=" + expiresInSeconds + "]";
    }
}
