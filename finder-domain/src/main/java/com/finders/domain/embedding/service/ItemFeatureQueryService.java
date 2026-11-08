package com.finders.domain.embedding.service;

import com.finders.domain.embedding.config.EmbeddingIndexProperties;
import com.finders.domain.embedding.domain.*;
import com.finders.domain.embedding.repository.ItemEmbeddingRepository;
import com.finders.external.ai.AiProperties;
import org.springframework.stereotype.Service;
import java.util.Collection;
import java.util.Map;

@Service
public class ItemFeatureQueryService {
    private final ItemEmbeddingRepository repository;
    private final AiProperties models;
    private final EmbeddingIndexProperties indexing;
    public ItemFeatureQueryService(ItemEmbeddingRepository repository, AiProperties models, EmbeddingIndexProperties indexing) {
        this.repository = repository; this.models = models; this.indexing = indexing;
    }
    public Map<Long, FeatureSnapshot> loadFeatures(ItemEmbedding.ItemType type, Collection<Long> ids) {
        if (!indexing.isEnabled() || ids.isEmpty()) return Map.of();
        if (type == null || ids.stream().anyMatch(id -> id == null || id <= 0))
            throw new IllegalArgumentException("Invalid item keys");
        return repository.loadFeatures(type, ids, TextPipeline.expected(models), ImagePipeline.expected(models));
    }
}
