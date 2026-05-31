package com.finders.app.lostitem.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.app.common.doc.OpenApiConstants;
import com.finders.app.common.doc.schema.ApiResponseLostItemCommentDoc;
import com.finders.app.common.doc.schema.ApiResponseLostItemCommentListDoc;
import com.finders.app.common.doc.schema.ApiResponseVoidDoc;
import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.lostitem.LostItemCommentCreateRequest;
import com.finders.common.dto.lostitem.LostItemCommentResponse;
import com.finders.common.dto.lostitem.LostItemCommentUpdateRequest;
import com.finders.domain.lostitem.service.LostItemCommentService;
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

@Tag(name = "LostItemComment", description = "분실물 댓글")
@RestController
@RequestMapping("/api/v1/lost-items")
@RequiredArgsConstructor
public class LostItemCommentController {

    private final LostItemCommentService lostItemCommentService;

    @Operation(
            summary = "분실물 댓글 목록 조회",
            description = "해당 분실물의 댓글을 작성 시각 오름차순으로 반환합니다. 인증 불필요."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemCommentListDoc.class),
                            examples = {
                                    @ExampleObject(
                                            name = "목록 있음",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_COMMENT_LIST_200
                                    ),
                                    @ExampleObject(
                                            name = "목록 없음",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_COMMENT_LIST_200_EMPTY
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "분실물 없음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(
                                    name = "없음",
                                    value = ApiResponseOpenApiExamples.LOST_ITEM_NOT_FOUND_404
                            )
                    )
            )
    })
    @GetMapping("/{lostItemId}/comments")
    public ResponseEntity<ApiResponse<List<LostItemCommentResponse>>> list(
            @PathVariable Long lostItemId
    ) {
        List<LostItemCommentResponse> responses = lostItemCommentService.listByLostItemId(lostItemId);
        return ResponseEntity.ok(ApiResponse.success(responses, "분실물 댓글 목록 조회 성공"));
    }

    @Operation(
            summary = "분실물 댓글 작성",
            description = "JSON body로 댓글을 등록합니다. JWT 필요. 미인증 시 Spring Security 기본 403 (ApiResponse 아님)."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "작성 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemCommentDoc.class),
                            examples = @ExampleObject(
                                    name = "성공",
                                    value = ApiResponseOpenApiExamples.LOST_ITEM_COMMENT_CREATE_200
                            )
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
                    description = "분실물 없음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(
                                    name = "없음",
                                    value = ApiResponseOpenApiExamples.LOST_ITEM_NOT_FOUND_404
                            )
                    )
            )
    })
    @PostMapping("/{lostItemId}/comments")
    public ResponseEntity<ApiResponse<LostItemCommentResponse>> create(
            @PathVariable Long lostItemId,
            Authentication authentication,
            @Valid @RequestBody LostItemCommentCreateRequest request
    ) {
        LostItemCommentResponse response = lostItemCommentService.create(authentication.getName(), lostItemId, request);
        return ResponseEntity.ok(ApiResponse.success(response, "분실물 댓글이 등록되었습니다."));
    }

    @Operation(
            summary = "분실물 댓글 수정",
            description = "댓글 작성자만 내용을 수정할 수 있습니다. JWT 필요."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "수정 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemCommentDoc.class),
                            examples = @ExampleObject(
                                    name = "성공",
                                    value = ApiResponseOpenApiExamples.LOST_ITEM_COMMENT_UPDATE_200
                            )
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
                    description = "JWT 미인증(Spring 기본 JSON) 또는 작성자 아님(ApiResponse)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = {
                                    @ExampleObject(
                                            name = "미인증",
                                            value = ApiResponseOpenApiExamples.AUTHENTICATION_REQUIRED_403
                                    ),
                                    @ExampleObject(
                                            name = "작성자 아님",
                                            value = ApiResponseOpenApiExamples.COMMENT_FORBIDDEN_403
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "댓글 없음 또는 해당 분실물의 댓글이 아님",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(
                                    name = "댓글 없음",
                                    value = ApiResponseOpenApiExamples.COMMENT_NOT_FOUND_404
                            )
                    )
            )
    })
    @PatchMapping("/{lostItemId}/comments/{commentId}")
    public ResponseEntity<ApiResponse<LostItemCommentResponse>> update(
            @PathVariable Long lostItemId,
            @PathVariable Long commentId,
            Authentication authentication,
            @Valid @RequestBody LostItemCommentUpdateRequest request
    ) {
        LostItemCommentResponse response = lostItemCommentService.update(authentication.getName(), lostItemId, commentId, request);
        return ResponseEntity.ok(ApiResponse.success(response, "분실물 댓글이 수정되었습니다."));
    }

    @Operation(
            summary = "분실물 댓글 삭제",
            description = "댓글 작성자만 삭제할 수 있습니다. JWT 필요."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "삭제 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(
                                    name = "성공",
                                    value = ApiResponseOpenApiExamples.LOST_ITEM_COMMENT_DELETE_200
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "JWT 미인증(Spring 기본 JSON) 또는 작성자 아님(ApiResponse)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = {
                                    @ExampleObject(
                                            name = "미인증",
                                            value = ApiResponseOpenApiExamples.AUTHENTICATION_REQUIRED_403
                                    ),
                                    @ExampleObject(
                                            name = "작성자 아님",
                                            value = ApiResponseOpenApiExamples.COMMENT_FORBIDDEN_403
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "댓글 없음 또는 해당 분실물의 댓글이 아님",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(
                                    name = "댓글 없음",
                                    value = ApiResponseOpenApiExamples.COMMENT_NOT_FOUND_404
                            )
                    )
            )
    })
    @DeleteMapping("/{lostItemId}/comments/{commentId}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable Long lostItemId,
            @PathVariable Long commentId,
            Authentication authentication
    ) {
        lostItemCommentService.delete(authentication.getName(), lostItemId, commentId);
        return ResponseEntity.ok(ApiResponse.success(null, "분실물 댓글이 삭제되었습니다."));
    }
}
