package com.finders.domain.match.store;

import com.finders.domain.embedding.domain.ImagePipeline;
import com.finders.domain.embedding.domain.TextPipeline;
import com.finders.domain.embedding.config.EmbeddingIndexProperties;
import com.finders.external.ai.AiProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Changes in model, normalization, or scoring semantics must not reuse previously ranked results. */
@Component
public class MatchCacheVersion {
    private static final String SCORING_SCHEMA = "jaccard-dino768-clamp-weights-v1";
    private final String namespace;

    public MatchCacheVersion(AiProperties properties, EmbeddingIndexProperties features) {
        String fingerprint = SCORING_SCHEMA + "\nfeatures=" + features.isEnabled() + "\n" + TextPipeline.expected(properties)
                + "\n" + ImagePipeline.expected(properties);
        try {
            namespace = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(fingerprint.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required for match cache versioning", e);
        }
    }

    public String namespace() {
        return namespace;
    }
}
