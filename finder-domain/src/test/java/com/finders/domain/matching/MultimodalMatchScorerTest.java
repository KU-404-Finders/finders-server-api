package com.finders.domain.matching;

import com.finders.common.enums.MatchWeightsCase;
import com.finders.domain.embedding.domain.FeatureSnapshot;
import com.finders.domain.embedding.domain.ImagePipeline;
import com.finders.domain.embedding.domain.TextPipeline;
import com.finders.domain.embedding.domain.TextTag;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MultimodalMatchScorerTest {
    private static final TextPipeline TEXT = new TextPipeline("gemini", "revision", "schema", "normalize", "input");
    private static final ImagePipeline IMAGE = new ImagePipeline("dinov2", "revision", "encoding");
    private static final Set<TextTag> TAGS = Set.of(new TextTag("color", "black"), new TextTag("object", "wallet"));
    private final MultimodalMatchScorer scorer = new MultimodalMatchScorer();

    @Test
    void allFourWeightCasesUseOnlyComparableFeatures() {
        FeatureSnapshot all = features(TAGS, vector(1, 0), true, true);
        FeatureSnapshot textOnly = features(TAGS, null, true, false);
        FeatureSnapshot imageOnly = features(Set.of(), vector(1, 0), false, true);
        assertScore(scorer.score(0.5, all, all), 0.8, MatchWeightsCase.LOCATION_TEXT_IMAGE);
        assertScore(scorer.score(0.5, all, imageOnly), 0.7, MatchWeightsCase.LOCATION_IMAGE);
        assertScore(scorer.score(0.5, all, textOnly), 0.6, MatchWeightsCase.LOCATION_TEXT);
        assertScore(scorer.score(0.5, all, null), 0.5, MatchWeightsCase.LOCATION_ONLY);
        assertScore(scorer.score(0.5, textOnly, imageOnly), 0.5, MatchWeightsCase.LOCATION_ONLY);
    }

    @Test
    void exactJaccardCountsAttributeAndValueTogether() {
        FeatureSnapshot left = features(TAGS, null, true, false);
        FeatureSnapshot right = features(Set.of(new TextTag("color", "black"), new TextTag("object", "bag")), null, true, false);
        assertThat(scorer.score(1.0, left, right).textScore()).isCloseTo(1.0 / 3.0, within(1e-12));
        FeatureSnapshot wrongAttribute = features(Set.of(new TextTag("material", "black")), null, true, false);
        assertThat(scorer.score(1.0, left, wrongAttribute).textScore()).isZero();
    }

    @Test
    void emptyAndUnavailableTextDoNotCountAsZeroSimilarity() {
        FeatureSnapshot good = features(TAGS, null, true, false);
        for (FeatureSnapshot missing : new FeatureSnapshot[]{
                features(Set.of(), null, true, false), features(TAGS, null, false, false), null}) {
            var score = scorer.score(0.7, good, missing);
            assertThat(score.textScore()).isNull();
            assertScore(score, 0.7, MatchWeightsCase.LOCATION_ONLY);
        }
    }

    @Test
    void incompatiblePipelinesAreUnavailableIndependently() {
        FeatureSnapshot good = features(TAGS, vector(1, 0), true, true);
        FeatureSnapshot oldText = new FeatureSnapshot(TAGS, vector(1, 0), true, true, 1,
                new TextPipeline("gemini", "old", "schema", "normalize", "input"), IMAGE);
        FeatureSnapshot oldImage = new FeatureSnapshot(TAGS, vector(1, 0), true, true, 1, TEXT,
                new ImagePipeline("dinov2", "old", "encoding"));
        assertScore(scorer.score(0.5, good, oldText), 0.7, MatchWeightsCase.LOCATION_IMAGE);
        assertScore(scorer.score(0.5, good, oldImage), 0.6, MatchWeightsCase.LOCATION_TEXT);
    }

    @Test
    void cosinePreservesRawNegativeValueButRankingClampsAtZero() {
        FeatureSnapshot left = features(Set.of(), vector(2, 0), false, true);
        var opposite = scorer.score(0.5, left, features(Set.of(), vector(-3, 0), false, true));
        assertThat(opposite.rawImageCosine()).isEqualTo(-1);
        assertThat(opposite.imageScore()).isZero();
        assertScore(opposite, 0.3, MatchWeightsCase.LOCATION_IMAGE);
        var orthogonal = scorer.score(0.5, left, features(Set.of(), vector(0, 7), false, true));
        assertThat(orthogonal.imageScore()).isZero();
        var angled = scorer.score(0.5, left, features(Set.of(), vector(3, 4), false, true));
        assertThat(angled.rawImageCosine()).isCloseTo(0.6, within(1e-12));
    }

    @Test
    void invalidImageVectorsAreUnavailableAndCannotPoisonRanking() {
        FeatureSnapshot good = features(TAGS, vector(1, 0), true, true);
        for (double[] invalid : new double[][]{null, new double[768], new double[3], vector(Double.NaN, 0), vector(Double.POSITIVE_INFINITY, 0)}) {
            var score = scorer.score(0.5, good, features(TAGS, invalid, true, true));
            assertThat(score.imageScore()).isNull();
            assertThat(score.rawImageCosine()).isNull();
            assertScore(score, 0.6, MatchWeightsCase.LOCATION_TEXT);
        }
        assertScore(scorer.score(0.5, good, features(TAGS, vector(1, 0), true, false)), 0.6, MatchWeightsCase.LOCATION_TEXT);
    }

    @Test
    void cosineHandlesExtremeFiniteMagnitudeWithoutOverflow() {
        FeatureSnapshot huge = features(Set.of(), vector(Double.MAX_VALUE, Double.MAX_VALUE), false, true);
        assertThat(scorer.score(0.5, huge, huge).rawImageCosine()).isCloseTo(1, within(1e-12));
    }

    private static void assertScore(MultimodalMatchScore score, double expected, MatchWeightsCase weights) {
        assertThat(score.totalScore()).isCloseTo(expected, within(1e-12));
        assertThat(score.weightsCase()).isEqualTo(weights);
    }

    public static FeatureSnapshot features(Set<TextTag> tags, double[] image, boolean textAvailable, boolean imageAvailable) {
        return new FeatureSnapshot(tags, image, textAvailable, imageAvailable, 1, TEXT, IMAGE);
    }

    public static double[] vector(double x, double y) {
        double[] vector = new double[768];
        vector[0] = x;
        vector[1] = y;
        return vector;
    }
}
