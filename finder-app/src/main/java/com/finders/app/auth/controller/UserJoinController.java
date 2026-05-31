package com.finders.app.auth.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.app.common.doc.schema.ApiResponseVoidDoc;
import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.UserJoinRequest;
import com.finders.domain.user.service.UserJoinService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth-Join", description = "회원가입")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class UserJoinController {

    private final UserJoinService userJoinService;

    @Operation(
            summary = "회원가입",
            description = "이메일 인증번호 검증 후 계정을 생성합니다. 인증 불필요."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.JOIN_200)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "검증 실패 또는 비즈니스 오류 (message / errors 참고)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = {
                                    @ExampleObject(
                                            name = "필드 검증 실패",
                                            value = ApiResponseOpenApiExamples.JOIN_400_VALIDATION
                                    ),
                                    @ExampleObject(
                                            name = "인증번호 오류",
                                            value = ApiResponseOpenApiExamples.JOIN_400_AUTH_CODE
                                    ),
                                    @ExampleObject(
                                            name = "이미 가입된 이메일",
                                            value = ApiResponseOpenApiExamples.JOIN_400_BUSINESS
                                    )
                            }
                    )
            )
    })
    @PostMapping("/join")
    public ResponseEntity<ApiResponse<Void>> join(@Valid @RequestBody UserJoinRequest request) {
        userJoinService.join(request);
        return ResponseEntity.ok(ApiResponse.success(null, "회원가입이 완료되었습니다."));
    }
}
