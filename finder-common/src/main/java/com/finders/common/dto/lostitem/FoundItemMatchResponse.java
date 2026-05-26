package com.finders.common.dto.lostitem;

import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

@Schema(name = "FoundItemMatchResponse", description = "분실물 기준 습득물 매칭 후보")
@Getter
@Builder
@Jacksonized
public class FoundItemMatchResponse {

    @Schema(description = "위치 유사도 점수 (0.0~1.0)", example = "0.82")
    private final double locationScore;

    @Schema(description = "매칭된 습득물 요약")
    private final FoundItemSummaryResponse foundItem;
}
