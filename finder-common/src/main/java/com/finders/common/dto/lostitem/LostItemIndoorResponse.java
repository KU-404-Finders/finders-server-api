package com.finders.common.dto.lostitem;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

@Schema(name = "LostItemIndoorResponse")
@Getter
@Builder
public class LostItemIndoorResponse {

    @Schema(description = "건물명")
    private final String buildingName;

    @Schema(description = "층수")
    private final Integer floor;

    @Schema(description = "정렬 순서 (0부터)")
    private final int sortOrder;
}
