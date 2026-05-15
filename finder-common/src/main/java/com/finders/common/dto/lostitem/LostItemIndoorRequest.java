package com.finders.common.dto.lostitem;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Schema(name = "LostItemIndoorRequest", description = "분실 추정 위치(건물 내부)")
@Getter
@NoArgsConstructor
public class LostItemIndoorRequest {

    @Schema(description = "건물명", example = "행정관", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "건물명은 필수입니다.")
    private String buildingName;

    @Schema(description = "층수 (0 불가, -1=지하1층)", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "층수는 필수입니다.")
    private Integer floor;
}
