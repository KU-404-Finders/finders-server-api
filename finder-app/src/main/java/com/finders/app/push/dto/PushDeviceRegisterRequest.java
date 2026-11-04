package com.finders.app.push.dto;

import com.finders.domain.push.domain.PushPlatform;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "푸시 기기 등록 요청")
public record PushDeviceRegisterRequest(

        @NotNull(message = "기기 플랫폼은 필수입니다.")
        @Schema(description = "기기 플랫폼: ANDROID 또는 IOS", example = "IOS")
        PushPlatform platform,

        @NotBlank(message = "설치 식별자는 필수입니다.")
        @Size(max = 255, message = "설치 식별자는 255자 이하여야 합니다.")
        @Schema(description = "Firebase 설치 식별자")
        String installationId
) {
}
