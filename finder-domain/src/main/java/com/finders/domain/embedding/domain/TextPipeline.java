package com.finders.domain.embedding.domain;
import com.finders.external.ai.AiProperties;
public record TextPipeline(String model, String revision, String schemaVersion, String normalizationVersion, String inputVersion) {
    public static TextPipeline expected(AiProperties p) {
        return new TextPipeline(p.getTextModel(), p.getTextRevision(), p.getTextSchemaVersion(),
                p.getTextNormalizationVersion(), p.getTextInputVersion());
    }
}
