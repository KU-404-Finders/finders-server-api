package com.finders.app.common.doc.schema;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserMeData", description = "GET /api/v1/users/me 의 data 객체")
public class UserMeDataDoc {
    public Long id;
    @Schema(description = "USER 또는 ADMIN", example = "USER") public String role;
    @Schema(description = "관리자 여부", example = "false") public boolean admin;
    @Schema(description = "이용 제한 여부", example = "false") public boolean suspended;

    @Schema(description = "이메일", example = "student@konkuk.ac.kr")
    public String email;

    @Schema(description = "이름", example = "홍길동")
    public String name;

    @Schema(description = "등록한 습득물 개수", example = "2")
    public int foundItemCount;

    @Schema(description = "등록한 분실물 개수", example = "1")
    public int lostItemCount;
}
