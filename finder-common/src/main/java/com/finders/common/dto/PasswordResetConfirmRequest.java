package com.finders.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "일회용 토큰으로 새 비밀번호를 확정하는 요청")
public record PasswordResetConfirmRequest(
        @NotBlank(message = "비밀번호 재설정 토큰은 필수입니다.")
        @Size(max = 108, message = "비밀번호 재설정 토큰 형식이 올바르지 않습니다.")
        String resetToken,

        @Schema(description = "영문/숫자만 허용, 각각 1자 이상 포함, 6~72자. BCrypt 입력 한도를 적용합니다.", example = "finders123")
        @NotBlank(message = "새 비밀번호는 필수 입력값입니다.")
        @Size(max = 72, message = "비밀번호는 72자 이하여야 합니다.")
        @Pattern(
                regexp = "^(?=.*[A-Za-z])(?=.*\\d)[A-Za-z\\d]{6,}$",
                message = "비밀번호는 6자 이상이며, 영문과 숫자를 모두 포함해야 합니다."
        )
        String newPassword,

        @NotBlank(message = "새 비밀번호 확인은 필수 입력값입니다.")
        @Size(max = 72, message = "비밀번호 확인은 72자 이하여야 합니다.")
        String newPasswordConfirm
) {
    @Override
    public String toString() {
        return "PasswordResetConfirmRequest[REDACTED]";
    }
}
