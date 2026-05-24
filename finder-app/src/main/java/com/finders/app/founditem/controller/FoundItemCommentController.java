package com.finders.app.founditem.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.app.common.doc.OpenApiConstants;
import com.finders.app.common.doc.schema.ApiResponseFoundItemCommentDoc;
import com.finders.app.common.doc.schema.ApiResponseFoundItemCommentListDoc;
import com.finders.app.common.doc.schema.ApiResponseVoidDoc;
import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.founditem.FoundItemCommentCreateRequest;
import com.finders.common.dto.founditem.FoundItemCommentResponse;
import com.finders.domain.founditem.service.FoundItemCommentService;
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
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "FoundItemComment", description = "습득물 댓글")
@RestController
@RequestMapping("/api/v1/found-items")
@RequiredArgsConstructor
public class FoundItemCommentController {

    private final FoundItemCommentService foundItemCommentService;

    @Operation(
            summary = "습득물 댓글 목록 조회",
            description = "해당 습득물의 댓글을 작성 시각 오름차순으로 반환합니다. 인증 불필요."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseFoundItemCommentListDoc.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "습득물 없음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(
                                    name = "없음",
                                    value = ApiResponseOpenApiExamples.FOUND_ITEM_NOT_FOUND_404
                            )
                    )
            )
    })
    @GetMapping("/{foundItemId}/comments")
    public ResponseEntity<ApiResponse<List<FoundItemCommentResponse>>> list(
            @PathVariable Long foundItemId
    ) {
        List<FoundItemCommentResponse> responses = foundItemCommentService.listByFoundItemId(foundItemId);
        return ResponseEntity.ok(ApiResponse.success(responses, "습득물 댓글 목록 조회 성공"));
    }

    @Operation(
            summary = "습득물 댓글 작성",
            description = "JSON body로 댓글을 등록합니다. JWT 필요. 미인증 시 Spring Security 기본 403 (ApiResponse 아님)."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "작성 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseFoundItemCommentDoc.class)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "필드 검증 실패",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(
                                    name = "검증 실패",
                                    value = ApiResponseOpenApiExamples.VALIDATION_400
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "JWT 미제공·유효하지 않음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = @ExampleObject(
                                    name = "미인증",
                                    value = ApiResponseOpenApiExamples.AUTHENTICATION_REQUIRED_403
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "습득물 없음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(
                                    name = "없음",
                                    value = ApiResponseOpenApiExamples.FOUND_ITEM_NOT_FOUND_404
                            )
                    )
            )
    })
    @PostMapping("/{foundItemId}/comments")
    public ResponseEntity<ApiResponse<FoundItemCommentResponse>> create(
            @PathVariable Long foundItemId,
            Authentication authentication,
            @Valid @RequestBody FoundItemCommentCreateRequest request
    ) {
        FoundItemCommentResponse response = foundItemCommentService.create(authentication.getName(), foundItemId, request);
        return ResponseEntity.ok(ApiResponse.success(response, "습득물 댓글이 등록되었습니다."));
    }
}
