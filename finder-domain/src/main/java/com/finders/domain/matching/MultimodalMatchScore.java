package com.finders.domain.matching;

import com.finders.common.enums.MatchWeightsCase;

public record MultimodalMatchScore(
        double locationScore,
        Double textScore,
        Double imageScore,
        Double rawImageCosine,
        double totalScore,
        MatchWeightsCase weightsCase
) {
}
