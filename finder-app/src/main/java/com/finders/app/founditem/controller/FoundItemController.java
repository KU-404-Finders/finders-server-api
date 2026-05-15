package com.finders.app.founditem.controller;

import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.founditem.FoundItemCreateRequest;
import com.finders.common.dto.founditem.FoundItemResponse;
import com.finders.domain.founditem.service.FoundItemService;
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

@Tag(name = "FoundItem", description = "습득물")
@RestController
@RequestMapping("/api/v1/found-items")
@RequiredArgsConstructor
public class FoundItemController {

    private final FoundItemService foundItemService;

    @Operation(summary = "습득물 상세 조회", description = "습득물 ID로 상세 정보를 조회합니다. 인증 없이 호출할 수 있습니다.")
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
}
