package com.finders.common.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 발송된 이메일 인증번호는 회원가입 요청 시 함께 제출·검증됩니다.
@Schema(
        name = "UserJoinRequest",
        description = "회원가입 요청 바디입니다. 인증번호는 발송 API로 받은 값을 포함합니다."
)
@Getter
@NoArgsConstructor
public class UserJoinRequest {

    @Schema(
            description = "건국대학교 이메일(@konkuk.ac.kr)만 허용됩니다.",
            example = "hong@konkuk.ac.kr",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    @NotBlank(message = "이메일은 필수 입력값입니다.")
    @Pattern(
            regexp = "^[A-Za-z0-9._%+-]+@konkuk\\.ac\\.kr$",
            message = "건국대학교 이메일(@konkuk.ac.kr)만 사용 가능합니다."
    )
    private String email;

    @Schema(
            description = "이메일로 발송된 인증 코드입니다. 회원가입 시 서버에서 일치 여부를 검증합니다.",
            example = "482913",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    @NotBlank(message = "이메일 인증 코드는 필수입니다.")
    private String authCode;

    @Schema(
            description = "6자 이상, 영문과 숫자를 각각 1자 이상 포함해야 합니다.",
            example = "finders1",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    @NotBlank(message = "비밀번호는 필수 입력값입니다.")
    @Pattern(
            regexp = "^(?=.*[A-Za-z])(?=.*\\d)[A-Za-z\\d]{6,}$",
            message = "비밀번호는 6자 이상이며, 영문과 숫자를 모두 포함해야 합니다."
    )
    private String password;

    @Schema(
            description = "실명(한글 2~5자).",
            example = "홍길동",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    @NotBlank(message = "이름은 필수 입력값입니다.")
    @Pattern(regexp = "^[가-힣]{2,5}$", message = "이름은 한글 2~5자여야 합니다.")
    private String name;
}