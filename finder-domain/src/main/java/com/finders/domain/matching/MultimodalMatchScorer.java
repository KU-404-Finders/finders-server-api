package com.finders.domain.matching;

import com.finders.common.enums.MatchWeightsCase;
import com.finders.domain.embedding.domain.FeatureSnapshot;
import com.finders.domain.embedding.domain.TextTag;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Pure scoring of persisted features. No model invocation or remote call happens here.
 *
 * <p>Total = 0.40·location + 0.30·text + 0.30·image + category adjustment, clamped to [0, 1].
 * A modality that is missing contributes 0; the weights are not redistributed, so a post that
 * carries less information cannot outrank an equally located post that carries more.
 *
 * <ul>
 *   <li>Text: attribute-weighted overlap (identifying attributes such as model/marking weigh more than color),
 *       multiplied by a confidence factor that grows with the number of shared tags. A shared
 *       campus building+room ({@code place_room} tag) is strong evidence and guarantees a text score of at
 *       least 0.5 (lowered from 0.9 on 2026-11-09 so that attribute overlap still separates posts in the same room).</li>
 *   <li>Image: DINOv2 cosine is calibrated on the 48-image dummy set, where unrelated objects sit near 0.1
 *       and the same object near 0.5+: values below 0.25 count as 0 and 0.85 or above as 1
 *       (floor lowered from 0.30 on 2026-11-09: 14% → 8% of same-object pairs were being zeroed).</li>
 *   <li>Category: same canonical category +0.10, different −0.30, unknown/기타 0.</li>
 * </ul>
 */
@Component
public class MultimodalMatchScorer {

    static final double LOCATION_WEIGHT = 0.40;
    static final double TEXT_WEIGHT = 0.30;
    static final double IMAGE_WEIGHT = 0.30;
    static final double SAME_CATEGORY_BONUS = 0.10;
    static final double DIFFERENT_CATEGORY_PENALTY = -0.30;
    static final double PLACE_ROOM_TEXT_SCORE = 0.50;
    static final double IMAGE_COSINE_FLOOR = 0.25;
    static final double IMAGE_COSINE_CEILING = 0.85;
    static final String PLACE_ROOM_ATTRIBUTE = "place_room";

    /** Relative evidence of each shared attribute; a matching model number says more than a matching color. */
    static final Map<String, Double> ATTRIBUTE_WEIGHTS = Map.ofEntries(
            Map.entry("object", 1.0), Map.entry("brand", 2.0), Map.entry("model", 4.0), Map.entry("color", 1.0),
            Map.entry("material", 1.0), Map.entry("marking", 5.0), Map.entry("shape", 2.0), Map.entry("damage", 3.0),
            Map.entry("part", 1.0), Map.entry("count", 1.0), Map.entry("connectivity", 1.0), Map.entry("function", 1.0),
            Map.entry("contents", 2.0));
    private static final Set<String> IDENTIFYING_ATTRIBUTES = Set.of("model", "marking");
    /** An identifier only relaxes the confidence correction when both extractions were this sure of it. */
    static final double IDENTIFYING_MIN_CONFIDENCE = 0.70;
    /** A shared room counts only when the place dictionary resolved it from a canonical or confirmed alias. */
    static final double PLACE_ROOM_MIN_CONFIDENCE = 0.90;
    private static final int DINO_DIMENSIONS = 768;

    public MultimodalMatchScore score(double locationScore, FeatureSnapshot left, FeatureSnapshot right) {
        return score(locationScore, left, right, null, null);
    }

    public MultimodalMatchScore score(double locationScore, FeatureSnapshot left, FeatureSnapshot right,
                                      String leftKind, String rightKind) {
        TextEvidence text = textEvidence(left, right);
        Double cosine = imageCosine(left, right);
        Double image = cosine == null ? null : calibrateImage(cosine);
        double category = categoryAdjustment(leftKind, rightKind);

        double total = LOCATION_WEIGHT * locationScore
                + (text == null ? 0.0 : TEXT_WEIGHT * text.score())
                + (image == null ? 0.0 : IMAGE_WEIGHT * image)
                + category;
        total = Math.max(0.0, Math.min(1.0, total));

        MatchWeightsCase weights;
        if (text != null && image != null) weights = MatchWeightsCase.LOCATION_TEXT_IMAGE;
        else if (image != null) weights = MatchWeightsCase.LOCATION_IMAGE;
        else if (text != null) weights = MatchWeightsCase.LOCATION_TEXT;
        else weights = MatchWeightsCase.LOCATION_ONLY;

        return new MultimodalMatchScore(locationScore,
                text == null ? null : text.score(), text == null ? null : text.confidence(),
                image, cosine, category, text != null && text.placeRoomMatch(), total, weights);
    }

    static double categoryAdjustment(String leftKind, String rightKind) {
        Optional<String> left = ItemCategoryResolver.canonical(leftKind);
        Optional<String> right = ItemCategoryResolver.canonical(rightKind);
        if (left.isEmpty() || right.isEmpty()) return 0.0;
        return left.get().equals(right.get()) ? SAME_CATEGORY_BONUS : DIFFERENT_CATEGORY_PENALTY;
    }

    /** Linear rescale of the cosine between the calibrated floor and ceiling. */
    static double calibrateImage(double cosine) {
        return Math.max(0.0, Math.min(1.0, (cosine - IMAGE_COSINE_FLOOR) / (IMAGE_COSINE_CEILING - IMAGE_COSINE_FLOOR)));
    }

    record TextEvidence(double score, double confidence, boolean placeRoomMatch) { }

    private TextEvidence textEvidence(FeatureSnapshot left, FeatureSnapshot right) {
        if (left == null || right == null || !left.textAvailable() || !right.textAvailable()
                || left.textPipeline() == null || !Objects.equals(left.textPipeline(), right.textPipeline())
                || left.normalizedTags() == null || right.normalizedTags() == null
                || left.normalizedTags().isEmpty() || right.normalizedTags().isEmpty()) {
            return null;
        }
        boolean placeRoomMatch = sharesPlaceRoom(left, right);
        Set<TextTag> leftTags = attributeTags(left.normalizedTags());
        Set<TextTag> rightTags = attributeTags(right.normalizedTags());

        double matchedWeight = 0.0;
        double unionWeight = 0.0;
        int matchedCount = 0;
        boolean identifyingMatch = false;
        Set<TextTag> union = new HashSet<>(leftTags);
        union.addAll(rightTags);
        for (TextTag tag : union) {
            double weight = ATTRIBUTE_WEIGHTS.getOrDefault(tag.attribute(), 1.0);
            unionWeight += weight;
            if (leftTags.contains(tag) && rightTags.contains(tag)) {
                matchedWeight += weight;
                matchedCount++;
                identifyingMatch |= isVerifiedIdentifier(tag, left, right);
            }
        }
        double overlap = unionWeight > 0 ? matchedWeight / unionWeight : 0.0;
        double confidence = confidence(matchedCount, identifyingMatch);
        double score = overlap * confidence;
        if (placeRoomMatch) {
            // Same building and room in both texts: treat as near-certain regardless of attribute overlap.
            score = Math.max(score, PLACE_ROOM_TEXT_SCORE);
            confidence = 1.0;
        }
        return new TextEvidence(score, confidence, placeRoomMatch);
    }

    /** Few shared tags are weak evidence unless one of them is an identifier (model number, engraving). */
    static double confidence(int matchedCount, boolean identifyingMatch) {
        if (matchedCount <= 0) return 0.0;
        if (matchedCount == 1) return identifyingMatch ? 0.85 : 0.5;
        if (matchedCount == 2) return identifyingMatch ? 0.95 : 0.75;
        return 1.0;
    }

    private static Set<TextTag> attributeTags(Set<TextTag> tags) {
        Set<TextTag> result = new HashSet<>();
        for (TextTag tag : tags) {
            if (!PLACE_ROOM_ATTRIBUTE.equals(tag.attribute())) result.add(tag);
        }
        return result;
    }

    /**
     * A model number or engraving relaxes the few-shared-tags penalty only when it is trustworthy:
     * the extractor was confident on both sides and the value looks like an identifier rather than a
     * stray word. Data stored before per-tag confidence (v3) never qualifies.
     */
    static boolean isVerifiedIdentifier(TextTag tag, FeatureSnapshot left, FeatureSnapshot right) {
        if (!IDENTIFYING_ATTRIBUTES.contains(tag.attribute())) return false;
        if (!atLeast(left.confidenceOf(tag), IDENTIFYING_MIN_CONFIDENCE) || !atLeast(right.confidenceOf(tag), IDENTIFYING_MIN_CONFIDENCE)) return false;
        return looksLikeIdentifier(tag);
    }

    static boolean looksLikeIdentifier(TextTag tag) {
        String value = tag.value() == null ? "" : tag.value().strip();
        if (value.length() < 3) return false;
        if ("model".equals(tag.attribute())) {
            // Product codes carry digits or Latin letters ("mxmaster3s", "a2698"); a bare Korean noun is not a model.
            return value.chars().anyMatch(c -> Character.isDigit(c) || (c < 128 && Character.isLetter(c)));
        }
        return true;
    }

    private static boolean atLeast(Double confidence, double minimum) {
        return confidence != null && confidence >= minimum;
    }

    private static boolean sharesPlaceRoom(FeatureSnapshot left, FeatureSnapshot right) {
        for (TextTag tag : left.normalizedTags()) {
            if (PLACE_ROOM_ATTRIBUTE.equals(tag.attribute()) && right.normalizedTags().contains(tag)
                    && atLeast(left.confidenceOf(tag), PLACE_ROOM_MIN_CONFIDENCE)
                    && atLeast(right.confidenceOf(tag), PLACE_ROOM_MIN_CONFIDENCE)) return true;
        }
        return false;
    }

    private Double imageCosine(FeatureSnapshot left, FeatureSnapshot right) {
        if (left == null || right == null || !left.imageAvailable() || !right.imageAvailable()
                || left.imagePipeline() == null || !Objects.equals(left.imagePipeline(), right.imagePipeline())) {
            return null;
        }
        double[] a = left.imageVector();
        double[] b = right.imageVector();
        if (a == null || b == null || a.length != DINO_DIMENSIONS || b.length != DINO_DIMENSIONS) {
            return null;
        }
        // Scale first so corrupt/extreme magnitudes cannot overflow dot products or norms.
        double scaleA = maxMagnitude(a);
        double scaleB = maxMagnitude(b);
        if (!(scaleA > 0.0) || !(scaleB > 0.0)) {
            return null;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < DINO_DIMENSIONS; i++) {
            double x = a[i] / scaleA;
            double y = b[i] / scaleB;
            dot += x * y;
            normA += x * x;
            normB += y * y;
        }
        return Math.max(-1.0, Math.min(1.0, dot / Math.sqrt(normA * normB)));
    }

    private double maxMagnitude(double[] vector) {
        double max = 0.0;
        for (double value : vector) {
            if (!Double.isFinite(value)) {
                return Double.NaN;
            }
            max = Math.max(max, Math.abs(value));
        }
        return max;
    }
}
