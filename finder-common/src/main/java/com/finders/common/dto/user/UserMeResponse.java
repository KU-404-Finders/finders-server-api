package com.finders.common.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

@Schema(name = "UserMeResponse", description = "내 정보 조회 응답")
@Getter
@Builder
@Jacksonized
public class UserMeResponse {

    @Schema(description = "사용자 ID", example = "1")
    private final Long id;

    @Schema(description = "회원 권한: USER 또는 ADMIN", example = "USER")
    private final String role;
    @Schema(description = "관리자 여부", example = "false")
    private final boolean admin;
    @Schema(description = "이용 제한 여부", example = "false")
    private final boolean suspended;

    @Schema(description = "이메일", example = "student@konkuk.ac.kr")
    private final String email;

    @Schema(description = "이름", example = "홍길동")
    private final String name;

    @Schema(description = "내 습득물 개수", example = "1")
    private final int foundItemCount;

    @Schema(description = "내 분실물 개수", example = "1")
    private final int lostItemCount;
}
