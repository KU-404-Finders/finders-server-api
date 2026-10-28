package com.finders.domain.matching;

import com.finders.common.enums.MatchWeightsCase;

/**
 * Similarity evidence for one candidate pair; none of the values is a probability.
 *
 * @param textScore          attribute-weighted overlap after confidence correction (null when not comparable)
 * @param textConfidence     multiplier applied for the amount of shared evidence (null when text is not comparable)
 * @param imageScore         calibrated DINOv2 cosine (null when not comparable)
 * @param categoryAdjustment bonus for the same category, penalty for a different one, 0 when unknown
 * @param placeRoomMatch     both texts name the same campus building and room
 */
public record MultimodalMatchScore(
        double locationScore,
        Double textScore,
        Double textConfidence,
        Double imageScore,
        Double rawImageCosine,
        double categoryAdjustment,
        boolean placeRoomMatch,
        double totalScore,
        MatchWeightsCase weightsCase
) {
}
