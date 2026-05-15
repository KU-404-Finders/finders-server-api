package com.finders.common.dto.lostitem;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Schema(name = "LostItemOutdoorRequest", description = "분실 추정 경로의 위·경도 점")
@Getter
@NoArgsConstructor
public class LostItemOutdoorRequest {

    @Schema(description = "위도", example = "37.5428785", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "위도는 필수입니다.")
    @DecimalMin(value = "-90.0", message = "위도는 -90 이상이어야 합니다.")
    @DecimalMax(value = "90.0", message = "위도는 90 이하여야 합니다.")
    private Double latitude;

    @Schema(description = "경도", example = "127.0752507", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "경도는 필수입니다.")
    @DecimalMin(value = "-180.0", message = "경도는 -180 이상이어야 합니다.")
    @DecimalMax(value = "180.0", message = "경도는 180 이하여야 합니다.")
    private Double longitude;
}
