package com.finders.app.auth.controller;

import com.finders.app.auth.service.AuthService;
import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.app.common.doc.OpenApiConstants;
import com.finders.app.common.doc.schema.ApiResponseLoginResponseDoc;
import com.finders.app.common.doc.schema.ApiResponseVoidDoc;
import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.LoginRequest;
import com.finders.common.dto.LoginResponse;
import com.finders.common.dto.ReissueRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = "로그인·토큰 재발급·로그아웃")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "로그인", description = "이메일과 비밀번호로 로그인합니다. 정지 계정도 비밀번호 확인 후 403 응답의 data에 suspended=true와 5분짜리 withdrawalToken을 반환하며 Access/Refresh Token은 발급하지 않습니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "로그인 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLoginResponseDoc.class),
                            examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.LOGIN_200)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "이메일·비밀번호 오류 또는 요청 검증 실패",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = {
                                    @ExampleObject(
                                            name = "비밀번호 불일치",
                                            value = ApiResponseOpenApiExamples.LOGIN_400_PASSWORD
                                    ),
                                    @ExampleObject(
                                            name = "미가입 이메일",
                                            value = ApiResponseOpenApiExamples.LOGIN_400_EMAIL_NOT_REGISTERED
                                    ),
                                    @ExampleObject(
                                            name = "필드 검증 실패",
                                            value = ApiResponseOpenApiExamples.VALIDATION_400
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "이용 정지: 비밀번호 검증 후 탈퇴 전용 토큰만 반환",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiResponseLoginResponseDoc.class),
                    examples = @ExampleObject(value = "{\"success\":false,\"message\":\"이용이 정지된 계정입니다.\",\"data\":{\"userId\":1,\"admin\":false,\"suspended\":true,\"withdrawalToken\":\"eyJ.example\"}}")))
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        if (response.suspended()) {
            return ResponseEntity.status(403).body(new ApiResponse<>(false, "이용이 정지된 계정입니다.", response, null));
        }
        return ResponseEntity.ok(ApiResponse.success(response, "로그인 성공"));
    }

    @Operation(summary = "토큰 재발급", description = "Refresh Token을 검증한 뒤 Access/Refresh Token을 모두 재발급합니다. 인증 불필요.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "재발급 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLoginResponseDoc.class),
                            examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.REISSUE_200)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Refresh Token 오류 또는 요청 검증 실패",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = {
                                    @ExampleObject(
                                            name = "만료·Redis 불일치",
                                            value = ApiResponseOpenApiExamples.REISSUE_400_EXPIRED
                                    ),
                                    @ExampleObject(
                                            name = "유효하지 않은 토큰",
                                            value = ApiResponseOpenApiExamples.REISSUE_400_INVALID
                                    ),
                                    @ExampleObject(
                                            name = "Access Token 사용",
                                            value = ApiResponseOpenApiExamples.REISSUE_400_NOT_REFRESH_TOKEN
                                    ),
                                    @ExampleObject(
                                            name = "필드 검증 실패",
                                            value = ApiResponseOpenApiExamples.VALIDATION_400
                                    )
                            }
                    )
            )
    })
    @PostMapping("/reissue")
    public ResponseEntity<ApiResponse<LoginResponse>> reissue(@Valid @RequestBody ReissueRequest request) {
        LoginResponse response = authService.reissue(request);
        return ResponseEntity.ok(ApiResponse.success(response, "토큰 재발급 성공"));
    }

    @Operation(
            summary = "로그아웃",
            description = "Redis에 저장된 Refresh Token을 삭제합니다. Access Token은 만료 전까지 유효하므로 클라이언트에서 함께 폐기해야 합니다. "
                    + "JWT(Access Token) 필요. 미인증 시 Spring Security 기본 403 응답(ApiResponse 아님)."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "로그아웃 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.LOGOUT_200)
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
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@org.springframework.web.bind.annotation.RequestAttribute("authenticatedUserId") Long userId) {
        authService.logout(userId);
        return ResponseEntity.ok(ApiResponse.success(null, "로그아웃되었습니다."));
    }
}
