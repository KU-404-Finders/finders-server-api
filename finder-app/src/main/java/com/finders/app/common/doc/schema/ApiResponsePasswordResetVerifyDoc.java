package com.finders.app.common.doc.schema;

import com.finders.common.dto.PasswordResetVerifyResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "비밀번호 재설정 인증 성공 응답")
public record ApiResponsePasswordResetVerifyDoc(
        boolean success,
        String message,
        PasswordResetVerifyResponse data,
        Object errors
) {
}
