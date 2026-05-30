package com.finders.common.dto.founditem;

import com.finders.common.dto.lostitem.LostItemSummaryResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

@Schema(name = "LostItemMatchResponse", description = "습득물 기준 분실물 매칭 후보")
@Getter
@Builder
@Jacksonized
public class LostItemMatchResponse {

    @Schema(description = "위치 유사도 점수 (0.0~1.0)", example = "0.82")
    private final double locationScore;

    @Schema(description = "매칭된 분실물 요약")
    private final LostItemSummaryResponse lostItem;
}
