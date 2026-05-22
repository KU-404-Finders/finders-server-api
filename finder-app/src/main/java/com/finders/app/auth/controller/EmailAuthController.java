package com.finders.app.auth.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.app.common.doc.schema.ApiResponseVoidDoc;
import com.finders.common.dto.ApiResponse;
import com.finders.domain.user.service.EmailAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "EmailAuth", description = "이메일 인증번호 발송")
@RestController
@RequestMapping("/api/v1/auth/email")
@RequiredArgsConstructor
public class EmailAuthController {

    private final EmailAuthService emailAuthService;

    @Operation(
            summary = "이메일 인증번호 발송",
            description = "건국대 이메일로 6자리 인증번호를 발송하고 Redis에 5분간 저장합니다. 인증 불필요."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "발송 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "발송 성공", value = ApiResponseOpenApiExamples.EMAIL_SEND_200)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "요청 오류 (메일 발송 실패 등, ApiResponse 형식)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "오류", value = ApiResponseOpenApiExamples.EMAIL_SEND_400)
                    )
            )
    })
    @PostMapping("/send")
    public ResponseEntity<ApiResponse<Void>> sendCode(
            @Parameter(
                    name = "email",
                    description = "건국대학교 이메일(@konkuk.ac.kr)",
                    required = true,
                    example = "hong@konkuk.ac.kr"
            )
            @RequestParam String email
    ) {
        emailAuthService.sendVerificationCode(email);
        return ResponseEntity.ok(ApiResponse.success(null, "인증번호가 발송되었습니다."));
    }
}
