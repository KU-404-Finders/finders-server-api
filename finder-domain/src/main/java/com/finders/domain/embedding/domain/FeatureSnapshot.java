package com.finders.domain.embedding.domain;
import java.util.Set;
/** Unavailable modalities contain no matchable data; an empty successful extraction is unavailable. */
public record FeatureSnapshot(Set<TextTag> normalizedTags, double[] imageVector,
        boolean textAvailable, boolean imageAvailable, long sourceGeneration,
        TextPipeline textPipeline, ImagePipeline imagePipeline) {
    public FeatureSnapshot {
        normalizedTags = Set.copyOf(normalizedTags);
        imageVector = imageVector == null ? null : imageVector.clone();
    }
    @Override public double[] imageVector() { return imageVector == null ? null : imageVector.clone(); }
}
