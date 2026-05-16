package com.finders.app.founditem.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.founditem.FoundItemCreateRequest;
import com.finders.common.dto.founditem.FoundItemResponse;
import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.domain.founditem.service.FoundItemService;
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

@Tag(name = "FoundItem", description = "습득물")
@RestController
@RequestMapping("/api/v1/found-items")
@RequiredArgsConstructor
public class FoundItemController {

    private final FoundItemService foundItemService;

    @Operation(
            summary = "건물별 습득물 목록 조회",
            description = "지도에서 선택한 건물에 귀속된 SEARCHING 상태 습득물 목록을 반환합니다. "
                    + "귀속은 등록 시 폴리곤 경계 거리(50m) 기준으로 계산된 found_item_buildings 데이터를 사용합니다."
    )
    @GetMapping(params = "buildingName")
    public ResponseEntity<ApiResponse<List<FoundItemSummaryResponse>>> listByBuilding(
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
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "조회 성공",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ApiResponse.class),
                    examples = {
                            @ExampleObject(
                                    name = "INDOOR",
                                    value = ApiResponseOpenApiExamples.FOUND_ITEM_GET_200_INDOOR
                            ),
                            @ExampleObject(
                                    name = "OUTDOOR",
                                    value = ApiResponseOpenApiExamples.FOUND_ITEM_GET_200_OUTDOOR
                            )
                    }
            )
    )
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<FoundItemResponse>> getById(@PathVariable Long id) {
        FoundItemResponse response = foundItemService.getById(id);
        return ResponseEntity.ok(ApiResponse.success(response, "습득물 상세 조회 성공"));
    }

    @Operation(
            summary = "습득물 등록",
            description = "multipart/form-data로 image(파일 1개)와 request(JSON)를 전송합니다."
    )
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
            summary = "습득물 반환 완료",
            description = "SEARCHING 상태를 RETURNED로 변경합니다. 작성자 JWT가 필요합니다."
    )
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<FoundItemResponse>> completeReturn(
            @PathVariable Long id,
            Authentication authentication
    ) {
        FoundItemResponse response = foundItemService.completeReturn(authentication.getName(), id);
        return ResponseEntity.ok(ApiResponse.success(response, "습득물이 반환 완료 처리되었습니다."));
    }
}
