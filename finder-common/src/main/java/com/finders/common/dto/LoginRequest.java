package com.finders.common.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 로그인 요청 바디 DTO
 */
@Schema(name = "LoginRequest", description = "로그인 요청 바디입니다.")
public record LoginRequest(

        @Schema(description = "건국대학교 이메일", example = "hong@konkuk.ac.kr")
        @NotBlank(message = "이메일은 필수 입력값입니다.")
        String email,

        @Schema(description = "비밀번호", example = "finders1")
        @NotBlank(message = "비밀번호는 필수 입력값입니다.")
        String password
) {
}