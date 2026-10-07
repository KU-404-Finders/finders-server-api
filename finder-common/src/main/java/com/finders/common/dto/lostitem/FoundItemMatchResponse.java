package com.finders.common.dto.lostitem;

import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.common.enums.MatchWeightsCase;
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

    @Schema(description = "정규화된 (속성, 값) 집합의 Jaccard 유사도. 비교 불가 시 null")
    private final Double textScore;

    @Schema(description = "DINO 코사인 유사도를 [0,1]로 제한한 순위 점수. 확률이 아니며 비교 불가 시 null")
    private final Double imageScore;

    @Schema(description = "원본 DINO 코사인 유사도 [-1,1]. 비교 불가 시 null")
    private final Double rawImageCosine;

    @Schema(description = "위치·텍스트·이미지의 가중 유사도 [0,1]. 구버전 캐시에서는 null")
    private final Double totalScore;

    @Schema(description = "실제 비교 가능한 특징에 따라 적용된 가중치 경우")
    private final MatchWeightsCase weightsCase;

    @Schema(description = "매칭된 습득물 요약")
    private final FoundItemSummaryResponse foundItem;
}
