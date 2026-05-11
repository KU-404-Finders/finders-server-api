package com.finders.common.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(name = "ReissueRequest", description = "토큰 재발급 요청 바디입니다.")
public record ReissueRequest(
        @Schema(
                description = "재발급에 사용할 Refresh Token",
                example = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJob25nQGtvbmt1ay5hYy5rciIsInRva2VuX3R5cGUiOiJSRUZSRVNIIiwiaWF0IjoxNzEwMDAwMDAwLCJleHAiOjE3MTEyMDk2MDB9.signature",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        @NotBlank(message = "리프레시 토큰은 필수 입력값입니다.")
        String refreshToken
) {
}
