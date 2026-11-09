package com.finders.domain.matching;

import com.finders.common.enums.MatchWeightsCase;
import com.finders.domain.embedding.domain.FeatureSnapshot;
import com.finders.domain.embedding.domain.ImagePipeline;
import com.finders.domain.embedding.domain.TextPipeline;
import com.finders.domain.embedding.domain.TextTag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MultimodalMatchScorerTest {
    private static final TextPipeline TEXT = new TextPipeline("gemini", "revision", "schema", "normalize", "input");
    private static final ImagePipeline IMAGE = new ImagePipeline("dinov2", "revision", "encoding");
    private static final Set<TextTag> TAGS = Set.of(new TextTag("color", "black"), new TextTag("object", "wallet"));
    private final MultimodalMatchScorer scorer = new MultimodalMatchScorer();

    @Test
    void missingModalitiesContributeZeroInsteadOfRedistributingWeights() {
        FeatureSnapshot all = features(TAGS, vector(1, 0), true, true);
        FeatureSnapshot textOnly = features(TAGS, null, true, false);
        FeatureSnapshot imageOnly = features(Set.of(), vector(1, 0), false, true);
        // text: both tags shared → overlap 1.0 × confidence 0.75; image cosine 1.0 → calibrated 1.0
        assertScore(scorer.score(0.5, all, all), 0.2 + 0.3 * 0.75 + 0.3, MatchWeightsCase.LOCATION_TEXT_IMAGE);
        assertScore(scorer.score(0.5, all, imageOnly), 0.2 + 0.3, MatchWeightsCase.LOCATION_IMAGE);
        assertScore(scorer.score(0.5, all, textOnly), 0.2 + 0.3 * 0.75, MatchWeightsCase.LOCATION_TEXT);
        assertScore(scorer.score(0.5, all, null), 0.2, MatchWeightsCase.LOCATION_ONLY);
        assertScore(scorer.score(0.5, textOnly, imageOnly), 0.2, MatchWeightsCase.LOCATION_ONLY);
        // A post with no comparable features can no longer outrank one with matching features at the same location.
        assertThat(scorer.score(1.0, all, null).totalScore()).isLessThan(scorer.score(1.0, all, all).totalScore());
    }

    @Test
    void textOverlapIsAttributeWeightedAndRequiresMatchingAttribute() {
        FeatureSnapshot left = features(TAGS, null, true, false);
        FeatureSnapshot right = features(Set.of(new TextTag("color", "black"), new TextTag("object", "bag")), null, true, false);
        // shared color (1) over union color(1)+wallet(1)+bag(1) = 1/3, one shared non-identifying tag → × 0.5
        var score = scorer.score(1.0, left, right);
        assertThat(score.textScore()).isCloseTo((1.0 / 3.0) * 0.5, within(1e-12));
        assertThat(score.textConfidence()).isEqualTo(0.5);
        FeatureSnapshot wrongAttribute = features(Set.of(new TextTag("material", "black")), null, true, false);
        assertThat(scorer.score(1.0, left, wrongAttribute).textScore()).isZero();
        assertThat(scorer.score(1.0, left, wrongAttribute).textConfidence()).isZero();
    }

    @Test
    void identifyingAttributesWeighMoreAndRaiseConfidence() {
        Set<TextTag> base = Set.of(new TextTag("object", "이어폰"), new TextTag("color", "white"));
        FeatureSnapshot colorMatch = features(base, null, true, false);
        FeatureSnapshot otherColor = features(Set.of(new TextTag("object", "이어폰"), new TextTag("color", "black")), null, true, false);
        TextTag model = new TextTag("model", "airpodspro2");
        FeatureSnapshot withModel = features(Set.of(new TextTag("object", "이어폰"), model), null, true, false, Map.of(model, 0.92));
        FeatureSnapshot sameModel = features(Set.of(new TextTag("object", "가방"), model), null, true, false, Map.of(model, 0.81));
        double objectOnly = scorer.score(1.0, colorMatch, otherColor).textScore();   // object(1)/3 × 0.5
        double modelOnly = scorer.score(1.0, withModel, sameModel).textScore();      // model(4)/6 × 0.85 (verified identifier)
        assertThat(objectOnly).isCloseTo(1.0 / 3.0 * 0.5, within(1e-12));
        assertThat(modelOnly).isCloseTo(4.0 / 6.0 * 0.85, within(1e-12));
        assertThat(modelOnly).isGreaterThan(objectOnly);
        assertThat(MultimodalMatchScorer.confidence(3, false)).isEqualTo(1.0);
        assertThat(MultimodalMatchScorer.confidence(2, false)).isEqualTo(0.75);
        assertThat(MultimodalMatchScorer.confidence(2, true)).isEqualTo(0.95);
    }

    @Test
    void identifierBonusRequiresConfidentExtractionOnBothSidesAndAnIdentifierLikeValue() {
        TextTag model = new TextTag("model", "airpodspro2");
        FeatureSnapshot sure = features(Set.of(new TextTag("object", "이어폰"), model), null, true, false, Map.of(model, 0.9));
        FeatureSnapshot unsure = features(Set.of(new TextTag("object", "가방"), model), null, true, false, Map.of(model, 0.55));
        FeatureSnapshot legacy = features(Set.of(new TextTag("object", "가방"), model), null, true, false); // v3 rows: no confidence
        // Same weighted overlap (4/6) but only the plain 1-match multiplier 0.5 without a verified identifier.
        assertThat(scorer.score(1.0, sure, unsure).textScore()).isCloseTo(4.0 / 6.0 * 0.5, within(1e-12));
        assertThat(scorer.score(1.0, sure, legacy).textScore()).isCloseTo(4.0 / 6.0 * 0.5, within(1e-12));
        // A confident "model" that is just a Korean word is not treated as an identifier either.
        TextTag word = new TextTag("model", "검정");
        FeatureSnapshot a = features(Set.of(new TextTag("object", "지갑"), word), null, true, false, Map.of(word, 0.95));
        FeatureSnapshot b = features(Set.of(new TextTag("object", "가방"), word), null, true, false, Map.of(word, 0.95));
        assertThat(scorer.score(1.0, a, b).textConfidence()).isEqualTo(0.5);
        assertThat(MultimodalMatchScorer.looksLikeIdentifier(new TextTag("model", "mxmaster3s"))).isTrue();
        assertThat(MultimodalMatchScorer.looksLikeIdentifier(new TextTag("model", "ab"))).isFalse();
        assertThat(MultimodalMatchScorer.looksLikeIdentifier(new TextTag("marking", "JW 이니셜"))).isTrue();
    }

    @Test
    void sharedBuildingAndRoomLiftsTextScoreButBuildingAloneIsIgnored() {
        TextTag room = new TextTag("place_room", "신공학관:1010");
        FeatureSnapshot left = features(Set.of(new TextTag("object", "우산"), room), null, true, false, Map.of(room, 1.0));
        FeatureSnapshot right = features(Set.of(new TextTag("object", "지갑"), room), null, true, false, Map.of(room, 0.9));
        var score = scorer.score(0.5, left, right);
        assertThat(score.placeRoomMatch()).isTrue();
        assertThat(score.textScore()).isEqualTo(MultimodalMatchScorer.PLACE_ROOM_TEXT_SCORE);
        assertThat(score.textConfidence()).isEqualTo(1.0);
        // Different rooms in the same building: the room tag is excluded from the attribute overlap and gives nothing.
        TextTag otherRoomTag = new TextTag("place_room", "신공학관:1011");
        FeatureSnapshot otherRoom = features(Set.of(new TextTag("object", "지갑"), otherRoomTag), null, true, false, Map.of(otherRoomTag, 1.0));
        var noMatch = scorer.score(0.5, left, otherRoom);
        assertThat(noMatch.placeRoomMatch()).isFalse();
        assertThat(noMatch.textScore()).isZero();
        // An ambiguous alias (dictionary confidence 0.6) or legacy data without confidence does not qualify.
        FeatureSnapshot weak = features(Set.of(new TextTag("object", "지갑"), room), null, true, false, Map.of(room, 0.6));
        assertThat(scorer.score(0.5, left, weak).placeRoomMatch()).isFalse();
        FeatureSnapshot legacy = features(Set.of(new TextTag("object", "지갑"), room), null, true, false);
        assertThat(scorer.score(0.5, left, legacy).placeRoomMatch()).isFalse();
        // Room-only snapshots still count as comparable text (available, non-empty) with zero attribute overlap.
        FeatureSnapshot roomOnly = features(Set.of(room), null, true, false, Map.of(room, 1.0));
        assertThat(scorer.score(0.5, roomOnly, roomOnly).placeRoomMatch()).isTrue();
    }

    @Test
    void categoryAdjustsTotalAndUnknownKindsAreNeutral() {
        FeatureSnapshot all = features(TAGS, vector(1, 0), true, true);
        double neutral = scorer.score(0.5, all, all).totalScore();
        var same = scorer.score(0.5, all, all, "전자기기", "에어팟");
        var different = scorer.score(0.5, all, all, "지갑/카드", "우산");
        var unknown = scorer.score(0.5, all, all, "기타", "전자기기");
        assertThat(same.categoryAdjustment()).isEqualTo(MultimodalMatchScorer.SAME_CATEGORY_BONUS);
        assertThat(same.totalScore()).isCloseTo(Math.min(1.0, neutral + 0.10), within(1e-12));
        assertThat(different.categoryAdjustment()).isEqualTo(MultimodalMatchScorer.DIFFERENT_CATEGORY_PENALTY);
        assertThat(different.totalScore()).isCloseTo(Math.max(0.0, neutral - 0.30), within(1e-12));
        assertThat(unknown.categoryAdjustment()).isZero();
        assertThat(unknown.totalScore()).isCloseTo(neutral, within(1e-12));
        assertThat(scorer.score(0.1, null, null, "우산", "지갑").totalScore()).isZero();
    }

    @Test
    void emptyAndUnavailableTextDoNotCountAsZeroSimilarity() {
        FeatureSnapshot good = features(TAGS, null, true, false);
        for (FeatureSnapshot missing : new FeatureSnapshot[]{
                features(Set.of(), null, true, false), features(TAGS, null, false, false), null}) {
            var score = scorer.score(0.7, good, missing);
            assertThat(score.textScore()).isNull();
            assertThat(score.textConfidence()).isNull();
            assertScore(score, 0.28, MatchWeightsCase.LOCATION_ONLY);
        }
    }

    @Test
    void incompatiblePipelinesAreUnavailableIndependently() {
        FeatureSnapshot good = features(TAGS, vector(1, 0), true, true);
        FeatureSnapshot oldText = new FeatureSnapshot(TAGS, vector(1, 0), true, true, 1,
                new TextPipeline("gemini", "old", "schema", "normalize", "input"), IMAGE);
        FeatureSnapshot oldImage = new FeatureSnapshot(TAGS, vector(1, 0), true, true, 1, TEXT,
                new ImagePipeline("dinov2", "old", "encoding"));
        assertScore(scorer.score(0.5, good, oldText), 0.2 + 0.3, MatchWeightsCase.LOCATION_IMAGE);
        assertScore(scorer.score(0.5, good, oldImage), 0.2 + 0.3 * 0.75, MatchWeightsCase.LOCATION_TEXT);
    }

    @Test
    void imageCosineIsCalibratedBetweenFloorAndCeiling() {
        FeatureSnapshot left = features(Set.of(), vector(2, 0), false, true);
        var opposite = scorer.score(0.5, left, features(Set.of(), vector(-3, 0), false, true));
        assertThat(opposite.rawImageCosine()).isEqualTo(-1);
        assertThat(opposite.imageScore()).isZero();
        assertScore(opposite, 0.2, MatchWeightsCase.LOCATION_IMAGE);
        var orthogonal = scorer.score(0.5, left, features(Set.of(), vector(0, 7), false, true));
        assertThat(orthogonal.imageScore()).isZero();
        var angled = scorer.score(0.5, left, features(Set.of(), vector(3, 4), false, true));
        assertThat(angled.rawImageCosine()).isCloseTo(0.6, within(1e-12));
        assertThat(angled.imageScore()).isCloseTo((0.6 - 0.25) / 0.60, within(1e-12));
        assertThat(MultimodalMatchScorer.calibrateImage(0.25)).isZero();
        assertThat(MultimodalMatchScorer.calibrateImage(0.20)).isZero();
        assertThat(MultimodalMatchScorer.calibrateImage(0.9)).isEqualTo(1.0);
    }

    @Test
    void invalidImageVectorsAreUnavailableAndCannotPoisonRanking() {
        FeatureSnapshot good = features(TAGS, vector(1, 0), true, true);
        for (double[] invalid : new double[][]{null, new double[768], new double[3], vector(Double.NaN, 0), vector(Double.POSITIVE_INFINITY, 0)}) {
            var score = scorer.score(0.5, good, features(TAGS, invalid, true, true));
            assertThat(score.imageScore()).isNull();
            assertThat(score.rawImageCosine()).isNull();
            assertScore(score, 0.2 + 0.3 * 0.75, MatchWeightsCase.LOCATION_TEXT);
        }
        assertScore(scorer.score(0.5, good, features(TAGS, vector(1, 0), true, false)), 0.2 + 0.3 * 0.75, MatchWeightsCase.LOCATION_TEXT);
    }

    @Test
    void cosineHandlesExtremeFiniteMagnitudeWithoutOverflow() {
        FeatureSnapshot huge = features(Set.of(), vector(Double.MAX_VALUE, Double.MAX_VALUE), false, true);
        assertThat(scorer.score(0.5, huge, huge).rawImageCosine()).isCloseTo(1, within(1e-12));
    }

    @Test
    void categoryResolverMapsAliasesAndTreatsOtherAsUnknown() {
        assertThat(ItemCategoryResolver.canonical("에어팟 프로")).contains("전자기기");
        assertThat(ItemCategoryResolver.canonical("지갑/카드")).contains("지갑/카드");
        assertThat(ItemCategoryResolver.canonical("학생증")).contains("지갑/카드");
        assertThat(ItemCategoryResolver.canonical("텀블러")).contains("텀블러/컵");
        assertThat(ItemCategoryResolver.canonical("기타")).isEmpty();
        assertThat(ItemCategoryResolver.canonical("")).isEmpty();
        assertThat(ItemCategoryResolver.canonical(null)).isEmpty();
        assertThat(ItemCategoryResolver.canonical("블루투스 스피커")).isEmpty();
    }

    private static void assertScore(MultimodalMatchScore score, double expected, MatchWeightsCase weights) {
        assertThat(score.totalScore()).isCloseTo(expected, within(1e-12));
        assertThat(score.weightsCase()).isEqualTo(weights);
    }

    public static FeatureSnapshot features(Set<TextTag> tags, double[] image, boolean textAvailable, boolean imageAvailable) {
        return new FeatureSnapshot(tags, image, textAvailable, imageAvailable, 1, TEXT, IMAGE);
    }

    public static FeatureSnapshot features(Set<TextTag> tags, double[] image, boolean textAvailable, boolean imageAvailable,
                                           Map<TextTag, Double> confidence) {
        return new FeatureSnapshot(tags, image, textAvailable, imageAvailable, 1, TEXT, IMAGE, confidence);
    }

    public static double[] vector(double x, double y) {
        double[] vector = new double[768];
        vector[0] = x;
        vector[1] = y;
        return vector;
    }
}
