package com.finders.app.common.doc.schema;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserMeData", description = "GET /api/v1/users/me 의 data 객체")
public class UserMeDataDoc {

    @Schema(description = "JWT에 담긴 이메일", example = "student@konkuk.ac.kr")
    public String email;

    @Schema(description = "안내 메시지")
    public String message;
}
