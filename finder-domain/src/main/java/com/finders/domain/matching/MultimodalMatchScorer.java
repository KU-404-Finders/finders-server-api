package com.finders.domain.matching;

import com.finders.common.enums.MatchWeightsCase;
import com.finders.domain.embedding.domain.FeatureSnapshot;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Objects;

/** Pure scoring of persisted features. No model invocation or remote call happens here. */
@Component
public class MultimodalMatchScorer {

    private static final int DINO_DIMENSIONS = 768;

    public MultimodalMatchScore score(double locationScore, FeatureSnapshot left, FeatureSnapshot right) {
        Double text = textSimilarity(left, right);
        Double cosine = imageCosine(left, right);
        // Negative cosine does not contribute evidence of similarity; do not remap zero to 0.5.
        Double image = cosine == null ? null : Math.max(0.0, cosine);
        double total;
        MatchWeightsCase weights;
        if (text != null && image != null) {
            total = 0.4 * locationScore + 0.2 * text + 0.4 * image;
            weights = MatchWeightsCase.LOCATION_TEXT_IMAGE;
        } else if (image != null) {
            total = 0.6 * locationScore + 0.4 * image;
            weights = MatchWeightsCase.LOCATION_IMAGE;
        } else if (text != null) {
            total = 0.8 * locationScore + 0.2 * text;
            weights = MatchWeightsCase.LOCATION_TEXT;
        } else {
            total = locationScore;
            weights = MatchWeightsCase.LOCATION_ONLY;
        }
        return new MultimodalMatchScore(locationScore, text, image, cosine, total, weights);
    }

    private Double textSimilarity(FeatureSnapshot left, FeatureSnapshot right) {
        if (left == null || right == null || !left.textAvailable() || !right.textAvailable()
                || left.textPipeline() == null || !Objects.equals(left.textPipeline(), right.textPipeline())
                || left.normalizedTags() == null || right.normalizedTags() == null
                || left.normalizedTags().isEmpty() || right.normalizedTags().isEmpty()) {
            return null;
        }
        var intersection = new HashSet<>(left.normalizedTags());
        intersection.retainAll(right.normalizedTags());
        int unionSize = left.normalizedTags().size() + right.normalizedTags().size() - intersection.size();
        return (double) intersection.size() / unionSize;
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
