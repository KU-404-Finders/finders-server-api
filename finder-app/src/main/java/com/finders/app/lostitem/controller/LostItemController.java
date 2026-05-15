package com.finders.app.lostitem.controller;

import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.lostitem.LostItemCreateRequest;
import com.finders.common.dto.lostitem.LostItemResponse;
import com.finders.domain.lostitem.service.LostItemService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "LostItem", description = "분실물")
@RestController
@RequestMapping("/api/v1/lost-items")
@RequiredArgsConstructor
public class LostItemController {

    private final LostItemService lostItemService;

    @Operation(summary = "분실물 상세 조회", description = "분실물 ID로 상세 정보를 조회합니다. 인증 없이 호출할 수 있습니다.")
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
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<LostItemResponse>> create(
            Authentication authentication,
            @RequestPart("request") @Valid LostItemCreateRequest request,
            @RequestPart(value = "image", required = false) MultipartFile image
    ) {
        LostItemResponse response = lostItemService.create(authentication.getName(), request, image);
        return ResponseEntity.ok(ApiResponse.success(response, "분실물이 등록되었습니다."));
    }
}
