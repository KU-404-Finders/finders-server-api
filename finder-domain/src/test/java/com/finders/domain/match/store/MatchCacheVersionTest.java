package com.finders.domain.match.store;

import com.finders.external.ai.AiProperties;
import com.finders.domain.embedding.config.EmbeddingIndexProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MatchCacheVersionTest {
    @Test
    void samePipelineKeepsTheSameNamespace() {
        assertThat(version(new AiProperties()))
                .isEqualTo(version(new AiProperties()));
    }

    @Test
    void everyComparablePipelineVersionChangesTheNamespace() {
        AiProperties baseline = new AiProperties();
        String original = version(baseline);
        java.util.List<java.util.function.Consumer<AiProperties>> changes = java.util.List.of(
                p -> p.setTextModel("different"),
                p -> p.setTextRevision("different"),
                p -> p.setTextSchemaVersion("different"),
                p -> p.setTextNormalizationVersion("different"),
                p -> p.setTextInputVersion("different"),
                p -> p.setImageModel("different"),
                p -> p.setImageRevision("different"),
                p -> p.setImageEncodingVersion("different"));
        for (var change : changes) {
            AiProperties properties = new AiProperties();
            change.accept(properties);
            assertThat(version(properties)).isNotEqualTo(original);
        }
    }

    @Test
    void disablingFeaturesDoesNotServeAPreviouslyMultimodalCache() {
        EmbeddingIndexProperties features = new EmbeddingIndexProperties();
        features.setEnabled(true);
        String enabled = new MatchCacheVersion(new AiProperties(), features).namespace();
        features.setEnabled(false);
        assertThat(new MatchCacheVersion(new AiProperties(), features).namespace()).isNotEqualTo(enabled);
    }

    private static String version(AiProperties properties) {
        return new MatchCacheVersion(properties, new EmbeddingIndexProperties()).namespace();
    }
}
