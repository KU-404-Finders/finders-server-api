package com.finders.app.lostitem.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.common.dto.lostitem.LostItemCreateRequest;
import com.finders.common.dto.lostitem.LostItemCreateResponse;
import com.finders.common.dto.lostitem.LostItemResponse;
import com.finders.common.dto.lostitem.LostItemSummaryResponse;
import com.finders.domain.lostitem.service.LostItemService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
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
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "조회 성공",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = {
                            @ExampleObject(name = "목록 있음", value = ApiResponseOpenApiExamples.LOST_ITEM_LIST_200),
                            @ExampleObject(name = "목록 없음", value = ApiResponseOpenApiExamples.LOST_ITEM_LIST_200_EMPTY)
                    }
            )
    )
    @GetMapping
    public ResponseEntity<ApiResponse<List<LostItemSummaryResponse>>> listSearching() {
        List<LostItemSummaryResponse> responses = lostItemService.listSearching();
        return ResponseEntity.ok(ApiResponse.success(responses, "분실물 목록 조회 성공"));
    }

    @Operation(summary = "분실물 상세 조회", description = "분실물 ID로 상세 정보를 조회합니다. 인증 없이 호출할 수 있습니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "조회 성공",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.LOST_ITEM_GET_200)
            )
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "404",
            description = "분실물 없음",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = @ExampleObject(name = "없음", value = ApiResponseOpenApiExamples.LOST_ITEM_NOT_FOUND_404)
            )
    )
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<LostItemResponse>> getById(@PathVariable Long id) {
        LostItemResponse response = lostItemService.getById(id);
        return ResponseEntity.ok(ApiResponse.success(response, "분실물 상세 조회 성공"));
    }

    @Operation(
            summary = "분실물 등록",
            description = "multipart/form-data로 image(선택)와 request(JSON)를 전송합니다. "
                    + "건물 내 위치는 최대 3개, 실외 경로 점은 최대 10개이며, 둘 중 최소 하나는 비어 있지 않아야 합니다."
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "등록 성공",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.LOST_ITEM_CREATE_200)
            )
    )
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<LostItemCreateResponse>> create(
            Authentication authentication,
            @RequestPart("request") @Valid LostItemCreateRequest request,
            @RequestPart(value = "image", required = false) MultipartFile image
    ) {
        LostItemCreateResponse response = lostItemService.create(authentication.getName(), request, image);
        return ResponseEntity.ok(ApiResponse.success(response, "분실물이 등록되었습니다."));
    }

    @Operation(
            summary = "분실물 위치 매칭 후보 조회",
            description = "분실물 ID 기준으로 SEARCHING 상태 습득물 중 위치 유사도 상위 후보를 반환합니다. 인증 없이 호출할 수 있습니다."
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "조회 성공",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = {
                            @ExampleObject(name = "후보 있음", value = ApiResponseOpenApiExamples.LOST_ITEM_MATCHES_200),
                            @ExampleObject(name = "후보 없음", value = ApiResponseOpenApiExamples.LOST_ITEM_MATCHES_200_EMPTY)
                    }
            )
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "404",
            description = "분실물 없음",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = @ExampleObject(name = "없음", value = ApiResponseOpenApiExamples.LOST_ITEM_NOT_FOUND_404)
            )
    )
    @GetMapping("/{id}/matches")
    public ResponseEntity<ApiResponse<List<FoundItemMatchResponse>>> getMatches(@PathVariable Long id) {
        List<FoundItemMatchResponse> responses = lostItemService.getMatches(id);
        return ResponseEntity.ok(ApiResponse.success(responses, "분실물 위치 매칭 후보 조회 성공"));
    }

    @Operation(
            summary = "분실물 해결 완료",
            description = "SEARCHING 상태를 RETURNED로 변경합니다. 작성자 JWT가 필요합니다."
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "해결 완료",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.LOST_ITEM_RETURN_200)
            )
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "403",
            description = "작성자 아님",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = @ExampleObject(name = "권한 없음", value = ApiResponseOpenApiExamples.LOST_ITEM_FORBIDDEN_403)
            )
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "404",
            description = "분실물 없음",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = @ExampleObject(name = "없음", value = ApiResponseOpenApiExamples.LOST_ITEM_NOT_FOUND_404)
            )
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "409",
            description = "이미 해결 완료",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = @ExampleObject(name = "충돌", value = ApiResponseOpenApiExamples.LOST_ITEM_CONFLICT_409)
            )
    )
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<LostItemResponse>> completeReturn(
            @PathVariable Long id,
            Authentication authentication
    ) {
        LostItemResponse response = lostItemService.completeReturn(authentication.getName(), id);
        return ResponseEntity.ok(ApiResponse.success(response, "분실물이 해결 완료 처리되었습니다."));
    }
}
