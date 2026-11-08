package com.finders.domain.embedding.domain;
import com.finders.external.ai.AiProperties;
public record ImagePipeline(String model, String revision, String encodingVersion) {
    public static ImagePipeline expected(AiProperties p) {
        return new ImagePipeline(p.getImageModel(), p.getImageRevision(), p.getImageEncodingVersion());
    }
}
