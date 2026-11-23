package com.finders.domain.embedding.domain;
/** Published only after a guarded feature completion has committed. */
import java.util.UUID;

public record ItemFeaturesChangedEvent(ItemEmbedding.Key key, long sourceGeneration, UUID refreshToken) { }
