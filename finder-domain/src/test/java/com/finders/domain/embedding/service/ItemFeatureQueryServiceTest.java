package com.finders.domain.embedding.service;

import com.finders.common.enums.MatchWeightsCase;
import com.finders.domain.embedding.config.EmbeddingIndexProperties;
import com.finders.domain.embedding.domain.FeatureSnapshot;
import com.finders.domain.embedding.domain.ImagePipeline;
import com.finders.domain.embedding.domain.ItemEmbedding.ItemType;
import com.finders.domain.embedding.domain.TextPipeline;
import com.finders.domain.embedding.domain.TextTag;
import com.finders.domain.embedding.repository.ItemEmbeddingRepository;
import com.finders.domain.matching.MultimodalMatchScorer;
import com.finders.external.ai.AiProperties;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ItemFeatureQueryServiceTest {
    @Test
    void defaultProfileCanRankExistingPostsWithoutTouchingAnUnmigratedFeatureStore() {
        ItemEmbeddingRepository repository = mock(ItemEmbeddingRepository.class);
        var service = new ItemFeatureQueryService(repository, new AiProperties(), new EmbeddingIndexProperties());

        // Nonempty, valid IDs exercise the ordinary recommendation path, not the empty-input shortcut.
        var lost = service.loadFeatures(ItemType.LOST, List.of(7L));
        var found = service.loadFeatures(ItemType.FOUND, List.of(7L));
        var score = new MultimodalMatchScorer().score(0.72, lost.get(7L), found.get(7L));

        assertThat(lost).isEmpty();
        assertThat(found).isEmpty();
        assertThat(score.weightsCase()).isEqualTo(MatchWeightsCase.LOCATION_ONLY);
        assertThat(score.totalScore()).isCloseTo(0.72 * 0.40, org.assertj.core.api.Assertions.within(1e-12)); // location-only posts keep 40% of the weight
        assertThat(score.textScore()).isNull();
        assertThat(score.imageScore()).isNull();
        // No SQL access means item_search_documents need not exist when features are disabled.
        verifyNoInteractions(repository);
    }

    @Test
    void explicitlyEnabledFeaturesKeepSameNumericIdsSeparateAndRequireConfiguredPipelines() {
        ItemEmbeddingRepository repository = mock(ItemEmbeddingRepository.class);
        var models = new AiProperties();
        var indexing = new EmbeddingIndexProperties();
        indexing.setEnabled(true);
        var service = new ItemFeatureQueryService(repository, models, indexing);
        var text = TextPipeline.expected(models);
        var image = ImagePipeline.expected(models);
        var lost = new FeatureSnapshot(Set.of(new TextTag("object", "마우스")), null,
                true, false, 11L, text, null);
        var found = new FeatureSnapshot(Set.of(new TextTag("object", "지갑")), null,
                true, false, 12L, text, null);
        when(repository.loadFeatures(ItemType.LOST, List.of(7L), text, image)).thenReturn(Map.of(7L, lost));
        when(repository.loadFeatures(ItemType.FOUND, List.of(7L), text, image)).thenReturn(Map.of(7L, found));

        assertThat(service.loadFeatures(ItemType.LOST, List.of(7L))).containsEntry(7L, lost);
        assertThat(service.loadFeatures(ItemType.FOUND, List.of(7L))).containsEntry(7L, found);

        verify(repository).loadFeatures(ItemType.LOST, List.of(7L), text, image);
        verify(repository).loadFeatures(ItemType.FOUND, List.of(7L), text, image);
        verifyNoMoreInteractions(repository);
    }
}
