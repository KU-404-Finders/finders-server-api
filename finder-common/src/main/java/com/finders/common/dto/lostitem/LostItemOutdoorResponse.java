package com.finders.common.dto.lostitem;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

@Schema(name = "LostItemOutdoorResponse")
@Getter
@Builder
public class LostItemOutdoorResponse {

    @Schema(description = "위도")
    private final double latitude;

    @Schema(description = "경도")
    private final double longitude;

    @Schema(description = "경로 상 순서 (0부터)")
    private final int sortOrder;
}
