package com.finders.app.auth.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.app.common.doc.OpenApiConstants;
import com.finders.app.common.doc.schema.ApiResponseVoidDoc;
import com.finders.common.dto.ApiResponse;
import com.finders.domain.user.service.UserWithdrawalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth-Join", description = "회원 탈퇴")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class UserWithdrawalController {

    private final UserWithdrawalService userWithdrawalService;

    @Operation(
            summary = "회원 탈퇴",
            description = "본인 계정과 작성한 게시글·댓글을 삭제합니다. 이용 정지·게시글 상태와 관계없이 탈퇴 가능합니다. 채팅·신고 기록은 탈퇴 사용자로 보존합니다. 일반 Access Token 또는 로그인에서 받은 5분짜리 탈퇴 전용 토큰을 사용합니다. 같은 이메일 재가입은 새 회원 ID를 발급합니다. "
                    + "JWT 필요. 미인증 시 Spring Security 기본 403 응답(ApiResponse 아님)."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "탈퇴 완료",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "탈퇴 완료", value = ApiResponseOpenApiExamples.WITHDRAW_200)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "JWT 미제공·유효하지 않음 (Spring Security 기본 JSON)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = @ExampleObject(
                                    name = "미인증",
                                    value = ApiResponseOpenApiExamples.AUTHENTICATION_REQUIRED_403
                            )
                    )
            )
    })
    @DeleteMapping("/withdraw")
    public ResponseEntity<ApiResponse<Void>> withdraw(@org.springframework.web.bind.annotation.RequestAttribute("authenticatedUserId") Long userId) {
        userWithdrawalService.withdraw(userId);
        return ResponseEntity.ok(ApiResponse.success(null, "사용자 탈퇴 및 데이터 삭제가 완료되었습니다."));
    }
}
