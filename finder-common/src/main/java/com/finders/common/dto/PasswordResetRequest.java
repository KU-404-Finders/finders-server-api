package com.finders.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "비밀번호 재설정 인증번호 발송 요청")
public record PasswordResetRequest(
        @Schema(example = "student@konkuk.ac.kr")
        @NotBlank(message = "이메일은 필수 입력값입니다.")
        @Size(max = 254, message = "이메일은 254자 이하여야 합니다.")
        @Pattern(
                regexp = "^[A-Za-z0-9._%+-]+@konkuk\\.ac\\.kr$",
                message = "건국대학교 이메일(@konkuk.ac.kr)만 사용 가능합니다."
        )
        String email
) {
}
