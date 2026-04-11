package com.finders.app.auth.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.common.dto.ApiResponse;
import com.finders.domain.user.service.EmailAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "EmailAuth", description = "이메일 인증번호 발송·검증")
@RestController
@RequestMapping("/api/v1/auth/email")
@RequiredArgsConstructor
public class EmailAuthController {

    private final EmailAuthService emailAuthService;

    @Operation(summary = "이메일 인증번호 발송")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "발송 성공",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = {
                            @ExampleObject(name = "발송 성공", value = ApiResponseOpenApiExamples.EMAIL_SEND_200)
                    }
            )
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "요청 오류",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = {
                            @ExampleObject(name = "오류", value = ApiResponseOpenApiExamples.EMAIL_SEND_400)
                    }
            )
    )
    @PostMapping("/send")
    public ResponseEntity<ApiResponse<Void>> sendCode(@RequestParam String email) {
        emailAuthService.sendVerificationCode(email);
        return ResponseEntity.ok(ApiResponse.success(null, "인증번호가 발송되었습니다."));
    }

    @Operation(summary = "이메일 인증번호 검증")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "검증 성공",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = {
                            @ExampleObject(name = "검증 성공", value = ApiResponseOpenApiExamples.EMAIL_VERIFY_200)
                    }
            )
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "검증 실패",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = {
                            @ExampleObject(name = "검증 실패", value = ApiResponseOpenApiExamples.EMAIL_VERIFY_400)
                    }
            )
    )
    @PostMapping("/verify")
    public ResponseEntity<ApiResponse<Void>> verifyCode(@RequestParam String email, @RequestParam String code) {
        boolean isVerified = emailAuthService.verifyCode(email, code);

        if (isVerified) {
            return ResponseEntity.ok(ApiResponse.success(null, "인증에 성공하였습니다."));
        }
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail("인증번호가 일치하지 않거나 만료되었습니다."));
    }
}
