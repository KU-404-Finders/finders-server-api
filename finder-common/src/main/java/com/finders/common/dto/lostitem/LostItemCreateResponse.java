package com.finders.common.dto.lostitem;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Schema(name = "LostItemCreateResponse", description = "분실물 등록 응답")
@Getter
@Builder
public class LostItemCreateResponse {

    @Schema(description = "등록된 분실물")
    private final LostItemResponse lostItem;

    @Schema(description = "위치 기준 매칭 습득물 후보")
    private final List<FoundItemMatchResponse> matchedFoundItems;
}
