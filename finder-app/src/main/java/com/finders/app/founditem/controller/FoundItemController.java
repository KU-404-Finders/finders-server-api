package com.finders.app.founditem.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.app.common.doc.OpenApiConstants;
import com.finders.app.common.doc.schema.ApiResponseFoundItemMatchesResultDoc;
import com.finders.app.common.doc.schema.ApiResponseFoundItemResponseDoc;
import com.finders.app.common.doc.schema.ApiResponseFoundItemSummaryListDoc;
import com.finders.app.common.doc.schema.ApiResponseVoidDoc;
import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.founditem.FoundItemCreateRequest;
import com.finders.common.dto.founditem.FoundItemResponse;
import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.common.dto.match.FoundItemMatchesResult;
import com.finders.common.enums.MatchResultStatus;
import com.finders.domain.founditem.service.FoundItemService;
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

@Tag(name = "FoundItem", description = "습득물")
@RestController
@RequestMapping("/api/v1/found-items")
@RequiredArgsConstructor
public class FoundItemController {

    private final FoundItemService foundItemService;

    @Operation(
            summary = "건물별 습득물 목록 조회",
            description = "지도에서 선택한 건물에 귀속된 SEARCHING 상태 습득물 목록을 반환합니다. "
                    + "귀속은 등록 시 폴리곤 경계 거리(50m) 기준으로 계산된 found_item_buildings 데이터를 사용합니다. 인증 불필요."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseFoundItemSummaryListDoc.class),
                            examples = {
                                    @ExampleObject(name = "목록 있음", value = ApiResponseOpenApiExamples.FOUND_ITEM_LIST_200),
                                    @ExampleObject(name = "목록 없음", value = ApiResponseOpenApiExamples.FOUND_ITEM_LIST_200_EMPTY)
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "등록되지 않은 건물명",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "잘못된 건물명", value = ApiResponseOpenApiExamples.FOUND_ITEM_LIST_400)
                    )
            )
    })
    @GetMapping(params = "buildingName")
    public ResponseEntity<ApiResponse<List<FoundItemSummaryResponse>>> listByBuilding(
            @Parameter(
                    name = "buildingName",
                    description = "캠퍼스에 등록된 건물명",
                    required = true,
                    example = "행정관"
            )
            @RequestParam String buildingName
    ) {
        List<FoundItemSummaryResponse> responses = foundItemService.listByBuilding(buildingName);
        return ResponseEntity.ok(ApiResponse.success(responses, "건물별 습득물 목록 조회 성공"));
    }

    @Operation(
            summary = "습득물 상세 조회",
            description = "습득물 ID로 상세 정보를 조회합니다. 인증 없이 호출할 수 있습니다. "
                    + "associatedBuildingNames는 지도 건물별 목록 조회에 쓰이는 귀속 건물(등록 시 서버 계산)입니다."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseFoundItemResponseDoc.class),
                            examples = {
                                    @ExampleObject(name = "INDOOR", value = ApiResponseOpenApiExamples.FOUND_ITEM_GET_200_INDOOR),
                                    @ExampleObject(name = "OUTDOOR", value = ApiResponseOpenApiExamples.FOUND_ITEM_GET_200_OUTDOOR)
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "습득물 없음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "없음", value = ApiResponseOpenApiExamples.FOUND_ITEM_NOT_FOUND_404)
                    )
            )
    })
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<FoundItemResponse>> getById(@PathVariable Long id) {
        FoundItemResponse response = foundItemService.getById(id);
        return ResponseEntity.ok(ApiResponse.success(response, "습득물 상세 조회 성공"));
    }

    @Operation(
            summary = "습득물 등록",
            description = "multipart/form-data로 image(파일 1개, 필수)와 request(JSON)를 전송합니다. "
                    + "JWT 필요. 미인증 시 Spring Security 기본 403 응답(ApiResponse 아님)."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @Parameters({
            @Parameter(
                    name = "request",
                    description = "습득물 등록 JSON (FoundItemCreateRequest)",
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FoundItemCreateRequest.class)
                    )
            ),
            @Parameter(
                    name = "image",
                    description = "습득물 사진 (JPEG/PNG/WEBP, 최대 10MB)",
                    required = true,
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
                            schema = @Schema(implementation = ApiResponseFoundItemResponseDoc.class),
                            examples = {
                                    @ExampleObject(name = "INDOOR", value = ApiResponseOpenApiExamples.FOUND_ITEM_CREATE_200_INDOOR),
                                    @ExampleObject(name = "OUTDOOR", value = ApiResponseOpenApiExamples.FOUND_ITEM_CREATE_200_OUTDOOR)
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
                                            name = "사진 필수",
                                            value = ApiResponseOpenApiExamples.FOUND_ITEM_CREATE_400_IMAGE_REQUIRED
                                    ),
                                    @ExampleObject(
                                            name = "이미지 용량 초과",
                                            value = ApiResponseOpenApiExamples.FOUND_ITEM_CREATE_400_IMAGE_SIZE
                                    ),
                                    @ExampleObject(
                                            name = "이미지 형식 오류",
                                            value = ApiResponseOpenApiExamples.FOUND_ITEM_CREATE_400_IMAGE_TYPE
                                    ),
                                    @ExampleObject(
                                            name = "필드 검증 실패",
                                            value = ApiResponseOpenApiExamples.FOUND_ITEM_CREATE_400_VALIDATION
                                    ),
                                    @ExampleObject(
                                            name = "캠퍼스 경계 밖",
                                            value = ApiResponseOpenApiExamples.FOUND_ITEM_CREATE_400_LOCATION_CAMPUS
                                    ),
                                    @ExampleObject(
                                            name = "미등록 건물",
                                            value = ApiResponseOpenApiExamples.FOUND_ITEM_CREATE_400_LOCATION_BUILDING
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
    public ResponseEntity<ApiResponse<FoundItemResponse>> create(
            Authentication authentication,
            @RequestPart("request") @Valid FoundItemCreateRequest request,
            @RequestPart("image") MultipartFile image
    ) {
        FoundItemResponse response = foundItemService.create(
                authentication.getName(),
                request,
                image
        );
        return ResponseEntity.ok(ApiResponse.success(response, "습득물이 등록되었습니다."));
    }

    @Operation(
            summary = "습득물 위치 매칭 후보 조회",
            description = "등록 직후 비동기로 계산된 매칭 결과를 조회합니다. "
                    + "계산 중이면 202 Accepted와 status=CALCULATING을 반환합니다. 인증 없이 호출할 수 있습니다."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "계산 완료",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseFoundItemMatchesResultDoc.class),
                            examples = {
                                    @ExampleObject(name = "후보 있음", value = ApiResponseOpenApiExamples.FOUND_ITEM_MATCHES_200),
                                    @ExampleObject(name = "후보 없음", value = ApiResponseOpenApiExamples.FOUND_ITEM_MATCHES_200_EMPTY)
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "202",
                    description = "매칭 계산 중",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseFoundItemMatchesResultDoc.class),
                            examples = @ExampleObject(name = "계산 중", value = ApiResponseOpenApiExamples.FOUND_ITEM_MATCHES_202)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "503",
                    description = "매칭 계산 실패 (재시도 중)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseFoundItemMatchesResultDoc.class),
                            examples = @ExampleObject(name = "실패", value = ApiResponseOpenApiExamples.FOUND_ITEM_MATCHES_503)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "습득물 없음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "없음", value = ApiResponseOpenApiExamples.FOUND_ITEM_NOT_FOUND_404)
                    )
            )
    })
    @GetMapping("/{id}/matches")
    public ResponseEntity<ApiResponse<FoundItemMatchesResult>> getMatches(@PathVariable Long id) {
        FoundItemMatchesResult result = foundItemService.getMatches(id);
        return toFoundItemMatchesResponse(result);
    }

    /**
     * domain이 준 status를 HTTP 코드로 변환.
     * CALCULATING → 202 (아직 Redis PENDING/RUNNING)
     * FAILED      → 503 (재시도 스케줄은 ItemMatchJobService가 이미 함)
     * COMPLETED   → 200 + matches
     */
    private ResponseEntity<ApiResponse<FoundItemMatchesResult>> toFoundItemMatchesResponse(
            FoundItemMatchesResult result
    ) {
        if (result.getStatus() == MatchResultStatus.CALCULATING) {
            return ResponseEntity.accepted()
                    .body(ApiResponse.success(result, "매칭 결과를 계산 중입니다."));
        }
        if (result.getStatus() == MatchResultStatus.FAILED) {
            return ResponseEntity.status(503)
                    .body(ApiResponse.success(result, "매칭 계산에 실패했습니다. 잠시 후 다시 시도해 주세요."));
        }
        return ResponseEntity.ok(ApiResponse.success(result, "습득물 위치 매칭 후보 조회 성공"));
    }

    @Operation(
            summary = "습득물 반환 완료",
            description = "SEARCHING 상태를 RETURNED로 변경합니다. 작성자 JWT가 필요합니다. "
                    + "미인증 시 Spring Security 기본 403 (ApiResponse 아님). 작성자가 아니면 403 ApiResponse."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "반환 완료",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseFoundItemResponseDoc.class),
                            examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.FOUND_ITEM_RETURN_200)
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
                                            value = ApiResponseOpenApiExamples.FOUND_ITEM_FORBIDDEN_403
                                    )
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "404",
                    description = "습득물 없음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "없음", value = ApiResponseOpenApiExamples.FOUND_ITEM_NOT_FOUND_404)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "409",
                    description = "이미 반환 완료",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseVoidDoc.class),
                            examples = @ExampleObject(name = "충돌", value = ApiResponseOpenApiExamples.FOUND_ITEM_CONFLICT_409)
                    )
            )
    })
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<FoundItemResponse>> completeReturn(
            @PathVariable Long id,
            Authentication authentication
    ) {
        FoundItemResponse response = foundItemService.completeReturn(authentication.getName(), id);
        return ResponseEntity.ok(ApiResponse.success(response, "습득물이 반환 완료 처리되었습니다."));
    }
}
