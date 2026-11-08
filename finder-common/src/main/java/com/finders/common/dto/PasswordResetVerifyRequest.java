package com.finders.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "6자리 인증번호 검증 요청")
public record PasswordResetVerifyRequest(
        @Schema(example = "student@konkuk.ac.kr")
        @NotBlank(message = "이메일은 필수 입력값입니다.")
        @Size(max = 254, message = "이메일은 254자 이하여야 합니다.")
        @Pattern(
                regexp = "^[A-Za-z0-9._%+-]+@konkuk\\.ac\\.kr$",
                message = "건국대학교 이메일(@konkuk.ac.kr)만 사용 가능합니다."
        )
        String email,

        @NotBlank(message = "인증번호는 필수 입력값입니다.")
        @Schema(example = "123456")
        @Pattern(
                regexp = "^\\d{6}$",
                message = "인증번호는 숫자 6자리여야 합니다."
        )
        String authCode
) {
    @Override
    public String toString() {
        return "PasswordResetVerifyRequest[REDACTED]";
    }
}
