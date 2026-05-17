package com.finders.common.dto.founditem;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Schema(name = "FoundItemCreateResponse", description = "습득물 등록 응답")
@Getter
@Builder
public class FoundItemCreateResponse {

    @Schema(description = "등록된 습득물")
    private final FoundItemResponse foundItem;

    @Schema(description = "위치 기준 매칭 분실물 후보")
    private final List<LostItemMatchResponse> matchedLostItems;
}
