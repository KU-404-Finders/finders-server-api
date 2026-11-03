package com.finders.app.push.controller;

import com.finders.app.common.doc.OpenApiConstants;
import com.finders.app.push.dto.PushDeviceRegisterRequest;
import com.finders.common.dto.ApiResponse;
import com.finders.domain.push.service.PushDeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@Tag(name = "PushDevice", description = "현재 사용자의 푸시 기기 관리")
@SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
@RestController
@RequestMapping("/api/v1/users/me/push-devices")
@RequiredArgsConstructor
public class PushDeviceController {

    private final PushDeviceService pushDeviceService;

    @Operation(
            summary = "푸시 기기 등록 또는 갱신",
            description = "현재 로그인한 사용자에게 기기를 연결합니다. "
                    + "이미 등록된 설치 식별자라면 연결된 사용자와 플랫폼을 갱신합니다."
    )
    @PutMapping
    public ApiResponse<Void> register(
            Authentication authentication,
            @Valid @RequestBody PushDeviceRegisterRequest request
    ) {
        pushDeviceService.register(
                authentication.getName(),
                request.platform(),
                request.installationId()
        );

        return ApiResponse.success(null, "푸시 기기 등록 성공");
    }

    @Operation(
            summary = "푸시 기기 연결 해제",
            description = "현재 사용자의 기기 연결을 해제합니다. "
                    + "연결이 없거나 다른 사용자에게 연결된 경우에도 성공으로 처리합니다."
    )
    @DeleteMapping("/{installationId}")
    public ApiResponse<Void> unregister(
            Authentication authentication,
            @PathVariable("installationId") String installationId
    ) {
        pushDeviceService.unregister(
                authentication.getName(),
                installationId
        );

        return ApiResponse.success(null, "푸시 기기 연결 해제 성공");
    }
}
