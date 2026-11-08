package com.finders.domain.embedding.domain;
import java.util.Map;
import java.util.Set;
/**
 * Unavailable modalities contain no matchable data; an empty successful extraction is unavailable.
 * {@code tagConfidence} carries the extraction confidence per tag when the stored data has it (v4+);
 * tags without an entry are treated as unverified by the scorer.
 */
public record FeatureSnapshot(Set<TextTag> normalizedTags, double[] imageVector,
        boolean textAvailable, boolean imageAvailable, long sourceGeneration,
        TextPipeline textPipeline, ImagePipeline imagePipeline, Map<TextTag, Double> tagConfidence) {
    public FeatureSnapshot {
        normalizedTags = Set.copyOf(normalizedTags);
        imageVector = imageVector == null ? null : imageVector.clone();
        tagConfidence = tagConfidence == null ? Map.of() : Map.copyOf(tagConfidence);
    }
    public FeatureSnapshot(Set<TextTag> normalizedTags, double[] imageVector, boolean textAvailable,
            boolean imageAvailable, long sourceGeneration, TextPipeline textPipeline, ImagePipeline imagePipeline) {
        this(normalizedTags, imageVector, textAvailable, imageAvailable, sourceGeneration, textPipeline, imagePipeline, Map.of());
    }
    @Override public double[] imageVector() { return imageVector == null ? null : imageVector.clone(); }
    /** Confidence of a stored tag, or null when the data predates per-tag confidence. */
    public Double confidenceOf(TextTag tag) { return tagConfidence.get(tag); }
}
