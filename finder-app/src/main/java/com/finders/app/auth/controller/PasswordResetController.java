package com.finders.app.auth.controller;

import com.finders.app.common.doc.schema.ApiResponsePasswordResetVerifyDoc;
import com.finders.app.common.doc.schema.ApiResponseVoidDoc;
import com.finders.common.dto.*;
import com.finders.domain.user.service.PasswordResetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "PasswordReset", description = "이메일 인증 기반 비밀번호 재설정. JWT 불필요.")
@RestController
@RequestMapping("/api/v1/auth/password-reset")
@RequiredArgsConstructor
@ApiResponse(responseCode = "400", description = "입력값/인증번호/토큰 오류",
        content = @Content(schema = @Schema(implementation = ApiResponseVoidDoc.class)))
@ApiResponse(responseCode = "429", description = "요청 제한. Retry-After(초) 후 재시도",
        headers = @Header(name = "Retry-After", schema = @Schema(type = "integer")),
        content = @Content(schema = @Schema(implementation = ApiResponseVoidDoc.class)))
@ApiResponse(responseCode = "503", description = "Redis/메일 처리 대기열 장애. 잠시 후 재시도",
        content = @Content(schema = @Schema(implementation = ApiResponseVoidDoc.class)))
public class PasswordResetController {
    private final PasswordResetService resets;

    @Operation(summary = "재설정 인증번호 발송 접수", description = "가입 여부와 관계없이 동일한 200 응답. "
            + "메일은 비동기로 발송하며 코드 TTL 5분, 재요청 간격 60초, 이메일당 시간당 5회, IP당 시간당 20회.")
    @ApiResponse(responseCode = "200", description = "발송 접수(메일 도착 보장 아님)",
            content = @Content(schema = @Schema(implementation = ApiResponseVoidDoc.class)))
    @PostMapping("/request")
    public ResponseEntity<com.finders.common.dto.ApiResponse<Void>> requestReset(
            @Valid @RequestBody PasswordResetRequest body, HttpServletRequest request) {
        resets.requestReset(body, request.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                com.finders.common.dto.ApiResponse.success(null, "가입된 이메일인 경우 인증번호를 발송했습니다."));
    }

    @Operation(summary = "재설정 인증번호 검증", description = "숫자 6자리. 코드당 최대 5회, 성공한 코드는 재사용 불가. "
            + "resetToken 유효기간 600초. 이메일당 10분간 10회, IP당 10분간 60회.")
    @ApiResponse(responseCode = "200", description = "일회용 resetToken 발급",
            content = @Content(schema = @Schema(implementation = ApiResponsePasswordResetVerifyDoc.class)))
    @PostMapping("/verify")
    public ResponseEntity<com.finders.common.dto.ApiResponse<PasswordResetVerifyResponse>> verifyCode(
            @Valid @RequestBody PasswordResetVerifyRequest body, HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                com.finders.common.dto.ApiResponse.success(resets.verifyCode(body, request.getRemoteAddr()),
                        "이메일 인증이 완료되었습니다."));
    }

    @Operation(summary = "새 비밀번호 확정", description = "영문/숫자만 6~72자, 각각 1자 이상. "
            + "성공 시 resetToken 및 기존 Refresh Token 폐기. Access Token은 만료까지 유효. 자동 로그인하지 않음. "
            + "IP당 10분간 30회. 새 요청은 이전 코드와 토큰을 무효화함.")
    @ApiResponse(responseCode = "200", description = "변경 완료. 일반 로그인 필요",
            content = @Content(schema = @Schema(implementation = ApiResponseVoidDoc.class)))
    @PostMapping("/confirm")
    public ResponseEntity<com.finders.common.dto.ApiResponse<Void>> confirmReset(
            @Valid @RequestBody PasswordResetConfirmRequest body, HttpServletRequest request) {
        resets.confirmReset(body, request.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                com.finders.common.dto.ApiResponse.success(null, "비밀번호가 재설정되었습니다. 다시 로그인해 주세요."));
    }
}
