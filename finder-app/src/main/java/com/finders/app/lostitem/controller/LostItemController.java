package com.finders.app.lostitem.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.app.common.doc.OpenApiConstants;
import com.finders.app.common.doc.schema.ApiResponseLostItemMatchesResultDoc;
import com.finders.app.common.doc.schema.ApiResponseLostItemResponseDoc;
import com.finders.app.common.doc.schema.ApiResponseLostItemSummaryListDoc;
import com.finders.app.common.doc.schema.ApiResponseVoidDoc;
import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.lostitem.LostItemCreateRequest;
import com.finders.common.dto.lostitem.LostItemResponse;
import com.finders.common.dto.lostitem.LostItemSummaryResponse;
import com.finders.common.dto.lostitem.LostItemUpdateRequest;
import com.finders.common.dto.match.LostItemMatchesResult;
import com.finders.common.enums.MatchResultStatus;
import com.finders.domain.lostitem.service.LostItemService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "LostItem", description = "분실물")
@RestController
@RequestMapping("/api/v1/lost-items")
@RequiredArgsConstructor
public class LostItemController {

    private final LostItemService lostItemService;

    @Operation(
            summary = "분실물 목록 조회",
            description = "SEARCHING 상태 분실물을 createdAt 내림차순(최신순)으로 전체 반환합니다. 인증 불필요."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemSummaryListDoc.class),
                            examples = {
                                    @ExampleObject(name = "목록 있음", value = ApiResponseOpenApiExamples.LOST_ITEM_LIST_200),
                                    @ExampleObject(name = "목록 없음", value = ApiResponseOpenApiExamples.LOST_ITEM_LIST_200_EMPTY)
                            }
                    )
            )
    })
    @GetMapping
    public ResponseEntity<ApiResponse<List<LostItemSummaryResponse>>> listSearching() {
        List<LostItemSummaryResponse> responses = lostItemService.listSearching();
        return ResponseEntity.ok(ApiResponse.success(responses, "분실물 목록 조회 성공"));
    }

    @Operation(summary = "분실물 상세 조회", description = "분실물 ID로 상세 정보를 조회합니다. 인증 없이 호출할 수 있습니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemResponseDoc.class),
                            examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.LOST_ITEM_GET_200)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "분실물 없음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "없음", value = ApiResponseOpenApiExamples.LOST_ITEM_NOT_FOUND_404)
                    )
            )
    })
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<LostItemResponse>> getById(@PathVariable Long id) {
        LostItemResponse response = lostItemService.getById(id);
        return ResponseEntity.ok(ApiResponse.success(response, "분실물 상세 조회 성공"));
    }

    @Operation(
            summary = "분실물 등록",
            description = "multipart/form-data로 image(선택)와 request(JSON)를 전송합니다. "
                    + "건물 내 위치는 최대 3개, 실외 경로 점은 최대 10개이며, 둘 중 최소 하나는 비어 있지 않아야 합니다. "
                    + "JWT 필요. 미인증 시 Spring Security 기본 403 응답(ApiResponse 아님)."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @Parameters({
            @Parameter(
                    name = "request",
                    description = "분실물 등록 JSON (LostItemCreateRequest)",
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = LostItemCreateRequest.class)
                    )
            ),
            @Parameter(
                    name = "image",
                    description = "분실물 사진 (선택, JPEG/PNG/WEBP, 최대 10MB)",
                    required = false,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                            schema = @Schema(type = "string", format = "binary")
                    )
            )
    })
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "등록 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemResponseDoc.class),
                            examples = {
                                    @ExampleObject(name = "INDOOR", value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_200_INDOOR),
                                    @ExampleObject(name = "OUTDOOR", value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_200_OUTDOOR),
                                    @ExampleObject(name = "혼합", value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_200_MIXED)
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "이미지·위치·검증 오류",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = {
                                    @ExampleObject(
                                            name = "이미지 용량 초과",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_IMAGE_SIZE
                                    ),
                                    @ExampleObject(
                                            name = "이미지 형식 오류",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_IMAGE_TYPE
                                    ),
                                    @ExampleObject(
                                            name = "필드 검증 실패",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_VALIDATION
                                    ),
                                    @ExampleObject(
                                            name = "위치 최소 1개 필요",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_LOCATIONS_REQUIRED
                                    ),
                                    @ExampleObject(
                                            name = "캠퍼스 경계 밖",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_LOCATION_CAMPUS
                                    ),
                                    @ExampleObject(
                                            name = "미등록 건물",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_LOCATION_BUILDING
                                    )
                            }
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
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<LostItemResponse>> create(
            Authentication authentication,
            @RequestPart("request") @Valid LostItemCreateRequest request,
            @RequestPart(value = "image", required = false) MultipartFile image
    ) {
        LostItemResponse response = lostItemService.create(authentication.getName(), request, image);
        return ResponseEntity.ok(ApiResponse.success(response, "분실물이 등록되었습니다."));
    }

    @Operation(
            summary = "분실물 위치 매칭 후보 조회",
            description = "등록 직후 비동기로 계산된 매칭 결과를 조회합니다. "
                    + "계산 중이면 202 Accepted와 status=CALCULATING을 반환합니다. 인증 없이 호출할 수 있습니다."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "계산 완료",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemMatchesResultDoc.class),
                            examples = {
                                    @ExampleObject(name = "후보 있음", value = ApiResponseOpenApiExamples.LOST_ITEM_MATCHES_200),
                                    @ExampleObject(name = "후보 없음", value = ApiResponseOpenApiExamples.LOST_ITEM_MATCHES_200_EMPTY)
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "202",
                    description = "매칭 계산 중",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemMatchesResultDoc.class),
                            examples = @ExampleObject(name = "계산 중", value = ApiResponseOpenApiExamples.LOST_ITEM_MATCHES_202)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "503",
                    description = "매칭 계산 실패 (재시도 중)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemMatchesResultDoc.class),
                            examples = @ExampleObject(name = "실패", value = ApiResponseOpenApiExamples.LOST_ITEM_MATCHES_503)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "분실물 없음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "없음", value = ApiResponseOpenApiExamples.LOST_ITEM_NOT_FOUND_404)
                    )
            )
    })
    @GetMapping("/{id}/matches")
    public ResponseEntity<ApiResponse<LostItemMatchesResult>> getMatches(@PathVariable Long id) {
        LostItemMatchesResult result = lostItemService.getMatches(id);
        return toLostItemMatchesResponse(result);
    }

    /** FoundItemController.toFoundItemMatchesResponse 와 동일 (202/503/200 분기) */
    private ResponseEntity<ApiResponse<LostItemMatchesResult>> toLostItemMatchesResponse(
            LostItemMatchesResult result
    ) {
        if (result.getStatus() == MatchResultStatus.CALCULATING) {
            return ResponseEntity.accepted()
                    .body(ApiResponse.success(result, "매칭 결과를 계산 중입니다."));
        }
        if (result.getStatus() == MatchResultStatus.FAILED) {
            return ResponseEntity.status(503)
                    .body(ApiResponse.success(result, "매칭 계산에 실패했습니다. 잠시 후 다시 시도해 주세요."));
        }
        return ResponseEntity.ok(ApiResponse.success(result, "분실물 위치 매칭 후보 조회 성공"));
    }

    @Operation(
            summary = "분실물 수정",
            description = "multipart/form-data로 request(JSON)와 image(선택)를 전송합니다. "
                    + "새 image를 내면 기존 로컬 이미지 파일은 삭제되고 URL이 교체됩니다. "
                    + "SEARCHING 상태·작성자만 수정 가능. JWT 필요."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @Parameters({
            @Parameter(
                    name = "request",
                    description = "분실물 수정 JSON (LostItemUpdateRequest)",
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = LostItemUpdateRequest.class)
                    )
            ),
            @Parameter(
                    name = "image",
                    description = "분실물 사진 (선택, JPEG/PNG/WEBP, 최대 10MB)",
                    required = false,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                            schema = @Schema(type = "string", format = "binary")
                    )
            )
    })
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "수정 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemResponseDoc.class),
                            examples = @ExampleObject(
                                    name = "성공",
                                    value = ApiResponseOpenApiExamples.LOST_ITEM_UPDATE_200
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "이미지·위치·검증 오류",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = {
                                    @ExampleObject(
                                            name = "이미지 용량 초과",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_IMAGE_SIZE
                                    ),
                                    @ExampleObject(
                                            name = "이미지 형식 오류",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_IMAGE_TYPE
                                    ),
                                    @ExampleObject(
                                            name = "필드 검증 실패",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_VALIDATION
                                    ),
                                    @ExampleObject(
                                            name = "위치 미입력",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_LOCATIONS_REQUIRED
                                    ),
                                    @ExampleObject(
                                            name = "캠퍼스 경계 밖",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_LOCATION_CAMPUS
                                    ),
                                    @ExampleObject(
                                            name = "미등록 건물",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_400_LOCATION_BUILDING
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "JWT 미인증 또는 작성자 아님",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = {
                                    @ExampleObject(
                                            name = "미인증",
                                            value = ApiResponseOpenApiExamples.AUTHENTICATION_REQUIRED_403
                                    ),
                                    @ExampleObject(
                                            name = "작성자 아님",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_MODIFY_FORBIDDEN_403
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
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "이미 해결 완료",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(
                                    name = "충돌",
                                    value = ApiResponseOpenApiExamples.LOST_ITEM_MODIFY_CONFLICT_409
                            )
                    )
            )
    })
    @PatchMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<LostItemResponse>> update(
            @PathVariable Long id,
            Authentication authentication,
            @RequestPart("request") @Valid LostItemUpdateRequest request,
            @RequestPart(value = "image", required = false) MultipartFile image
    ) {
        LostItemResponse response = lostItemService.update(authentication.getName(), id, request, image);
        return ResponseEntity.ok(ApiResponse.success(response, "분실물이 수정되었습니다."));
    }

    @Operation(
            summary = "분실물 삭제",
            description = "작성자만 SEARCHING 상태 분실물을 삭제합니다. 댓글·매칭 job·이미지 파일도 함께 정리합니다. JWT 필요."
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
                                    value = ApiResponseOpenApiExamples.LOST_ITEM_DELETE_200
                            )
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "JWT 미인증 또는 작성자 아님",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = {
                                    @ExampleObject(
                                            name = "미인증",
                                            value = ApiResponseOpenApiExamples.AUTHENTICATION_REQUIRED_403
                                    ),
                                    @ExampleObject(
                                            name = "작성자 아님",
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_MODIFY_FORBIDDEN_403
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
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "이미 해결 완료",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(
                                    name = "충돌",
                                    value = ApiResponseOpenApiExamples.LOST_ITEM_MODIFY_CONFLICT_409
                            )
                    )
            )
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable Long id,
            Authentication authentication
    ) {
        lostItemService.delete(authentication.getName(), id);
        return ResponseEntity.ok(ApiResponse.success(null, "분실물이 삭제되었습니다."));
    }

    @Operation(
            summary = "분실물 해결 완료",
            description = "SEARCHING 상태를 RETURNED로 변경합니다. 작성자 JWT가 필요합니다. "
                    + "미인증 시 Spring Security 기본 403 (ApiResponse 아님). 작성자가 아니면 403 ApiResponse."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "해결 완료",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseLostItemResponseDoc.class),
                            examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.LOST_ITEM_RETURN_200)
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
                                            value = ApiResponseOpenApiExamples.LOST_ITEM_FORBIDDEN_403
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
                            examples = @ExampleObject(name = "없음", value = ApiResponseOpenApiExamples.LOST_ITEM_NOT_FOUND_404)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "이미 해결 완료",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "충돌", value = ApiResponseOpenApiExamples.LOST_ITEM_CONFLICT_409)
                    )
            )
    })
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<LostItemResponse>> completeReturn(
            @PathVariable Long id,
            Authentication authentication
    ) {
        LostItemResponse response = lostItemService.completeReturn(authentication.getName(), id);
        return ResponseEntity.ok(ApiResponse.success(response, "분실물이 해결 완료 처리되었습니다."));
    }
}
