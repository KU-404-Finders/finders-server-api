package com.finders.common.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "공통 API 응답 (success/message/data/errors)")
public record ApiResponse<T>(
        @Schema(description = "성공 여부")
        boolean success,
        @Schema(description = "메시지")
        String message,
        @Schema(description = "응답 데이터 (없으면 생략). 정지 계정 로그인 실패 시 탈퇴 안내 정보를 포함할 수 있습니다.")
        T data,
        @Schema(description = "검증 오류 등 (실패 시)")
        Object errors
) {

    public static <T> ApiResponse<T> success(T data, String message) {
        return new ApiResponse<>(true, message, data, null);
    }

    public static <T> ApiResponse<T> fail(String message, Object errors) {
        return new ApiResponse<>(false, message, null, errors);
    }

    public static <T> ApiResponse<T> fail(String message) {
        return fail(message, null);
    }
}
