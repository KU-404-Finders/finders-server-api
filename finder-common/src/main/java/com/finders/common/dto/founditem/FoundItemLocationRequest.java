package com.finders.common.dto.founditem;

import com.finders.common.enums.FoundLocationType;
import com.finders.common.validation.ValidFoundItemLocation;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

@ValidFoundItemLocation
@Schema(name = "FoundItemLocationRequest", description = "습득물 위치 정보")
@Getter
@NoArgsConstructor
public class FoundItemLocationRequest {

    @Schema(description = "위치 유형", example = "INDOOR", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "위치 유형은 필수입니다.")
    private FoundLocationType type; // INDOOR, OUTDOOR,

    @Schema(description = "건물명 (INDOOR)", example = "공학관")
    private String buildingName;

    @Schema(description = "층수 (INDOOR, 0 불가, -1=지하1층)", example = "1")
    private Integer floor;

    @Schema(description = "위도 (OUTDOOR)", example = "37.5428785")
    @DecimalMin(value = "-90.0", message = "위도는 -90 이상이어야 합니다.")
    @DecimalMax(value = "90.0", message = "위도는 90 이하여야 합니다.")
    private Double latitude;

    @Schema(description = "경도 (OUTDOOR)", example = "127.0752507")
    @DecimalMin(value = "-180.0", message = "경도는 -180 이상이어야 합니다.")
    @DecimalMax(value = "180.0", message = "경도는 180 이하여야 합니다.")
    private Double longitude;

}
