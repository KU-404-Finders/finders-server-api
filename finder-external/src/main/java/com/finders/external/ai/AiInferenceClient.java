package com.finders.external.ai;

import java.util.Optional;
public interface AiInferenceClient {
    Optional<TextAttributesResult> extractAttributes(String text);
    Optional<EmbeddingResult> embedImage(byte[] image, String contentType);
    default boolean isAvailable() { return true; }
}
