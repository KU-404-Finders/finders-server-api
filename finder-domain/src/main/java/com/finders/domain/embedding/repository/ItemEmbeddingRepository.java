package com.finders.domain.embedding.repository;

import com.finders.domain.embedding.domain.ItemEmbedding.ItemType;
import com.finders.domain.embedding.domain.ItemEmbedding.Job;
import com.finders.domain.embedding.domain.ItemEmbedding.Key;
import com.finders.domain.embedding.domain.ItemEmbedding.Modality;
import com.finders.domain.embedding.domain.ItemEmbedding.Refresh;
import com.finders.external.ai.EmbeddingResult;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.stream.Collectors;
import com.finders.domain.embedding.domain.*;
import com.finders.external.ai.TextAttributesResult;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.type.TypeReference;
import java.util.Optional;
import java.util.UUID;

/** Every method finishes its SQL statement before returning; no HTTP call owns a DB connection. */
@Repository
public class ItemEmbeddingRepository {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    public ItemEmbeddingRepository(JdbcClient jdbc, JsonMapper json) { this.jdbc = jdbc; this.json = json; }

    public Optional<Job> claim(int maxAttempts, long leaseSeconds) {
        UUID token = UUID.randomUUID();
        return jdbc.sql("""
                WITH candidate AS (
                    SELECT item_type, item_id,
                        (text_status IN ('PENDING','RETRY','PROCESSING') AND text_attempts < :max
                            AND text_next_attempt_at <= now()) AS do_text,
                        (image_status IN ('PENDING','RETRY','PROCESSING') AND image_attempts < :max
                            AND image_next_attempt_at <= now()) AS do_image
                    FROM item_search_documents
                    WHERE active AND (lease_until IS NULL OR lease_until < now())
                        AND ((text_status IN ('PENDING','RETRY','PROCESSING') AND text_attempts < :max
                                AND text_next_attempt_at <= now())
                            OR (image_status IN ('PENDING','RETRY','PROCESSING') AND image_attempts < :max
                                AND image_next_attempt_at <= now()))
                    ORDER BY least(text_next_attempt_at, image_next_attempt_at), item_type, item_id
                    FOR UPDATE SKIP LOCKED LIMIT 1
                )
                UPDATE item_search_documents d SET lease_token = :lease,
                    lease_until = now() + :seconds * interval '1 second',
                    text_status = CASE WHEN c.do_text THEN 'PROCESSING' ELSE d.text_status END,
                    image_status = CASE WHEN c.do_image THEN 'PROCESSING' ELSE d.image_status END,
                    text_attempts = d.text_attempts + CASE WHEN c.do_text THEN 1 ELSE 0 END,
                    image_attempts = d.image_attempts + CASE WHEN c.do_image THEN 1 ELSE 0 END,
                    updated_at = now()
                FROM candidate c WHERE d.item_type = c.item_type AND d.item_id = c.item_id
                RETURNING d.item_type, d.item_id, d.source_generation, d.match_text, d.image_url,
                    c.do_text, c.do_image
                """).param("max", maxAttempts).param("lease", token).param("seconds", leaseSeconds)
                .query((rs, row) -> new Job(new Key(ItemType.valueOf(rs.getString("item_type")), rs.getLong("item_id")),
                        rs.getLong("source_generation"), token, rs.getString("match_text"), rs.getString("image_url"),
                        rs.getBoolean("do_text"), rs.getBoolean("do_image"))).optional();
    }

    /** A crashed final attempt is terminal, even if no live worker recorded the failure. */
    public int expireExhausted(int maxAttempts, int limit) {
        return jdbc.sql("""
                WITH expired AS (
                    SELECT item_type, item_id FROM item_search_documents
                    WHERE lease_until < now() AND
                        ((text_status = 'PROCESSING' AND text_attempts >= :max)
                            OR (image_status = 'PROCESSING' AND image_attempts >= :max))
                    ORDER BY lease_until FOR UPDATE SKIP LOCKED LIMIT :limit
                )
                UPDATE item_search_documents d SET
                    text_status = CASE WHEN text_status = 'PROCESSING' AND text_attempts >= :max THEN 'FAILED' ELSE text_status END,
                    image_status = CASE WHEN image_status = 'PROCESSING' AND image_attempts >= :max THEN 'FAILED' ELSE image_status END,
                    text_error = CASE WHEN text_status = 'PROCESSING' AND text_attempts >= :max THEN 'LEASE_EXPIRED' ELSE text_error END,
                    image_error = CASE WHEN image_status = 'PROCESSING' AND image_attempts >= :max THEN 'LEASE_EXPIRED' ELSE image_error END,
                    lease_token = NULL, lease_until = NULL, updated_at = now()
                FROM expired e WHERE d.item_type = e.item_type AND d.item_id = e.item_id
                """).param("max", maxAttempts).param("limit", limit).update();
    }

    /** Generation AND lease prevent old source work and expired workers from writing. */
    public boolean completeText(Job job, TextAttributesResult result, TextPipeline expected) {
        TextPipeline actual = new TextPipeline(result.model(), result.revision(), result.schemaVersion(),
                result.normalizationVersion(), result.inputVersion());
        if (!expected.equals(actual)) throw new IllegalArgumentException("Unexpected text pipeline");
        return scoped(jdbc.sql("""
                UPDATE item_search_documents SET raw_entities=CAST(:entities AS jsonb), normalized_tags=CAST(:tags AS jsonb),
                    text_status='READY', text_model=:model, text_revision=:revision,
                    text_schema_version=:schema, text_normalization_version=:normalization, text_input_version=:input,
                    text_feature_generation=source_generation, text_feature_hash=text_source_hash,
                    text_extracted_at=now(), text_error=NULL, updated_at=now(),
                    feature_refresh_token=:refresh, feature_refresh_attempts=0, feature_refresh_next_at=now(), feature_refresh_error=NULL
                WHERE item_type=:type AND item_id=:id AND source_generation=:generation
                    AND lease_token=:lease AND active AND text_status='PROCESSING'
                """), job).param("entities", json.writeValueAsString(result.rawEntities()))
                .param("tags", json.writeValueAsString(result.normalizedTags()))
                .param("model", actual.model()).param("revision", actual.revision())
                .param("schema", actual.schemaVersion()).param("normalization", actual.normalizationVersion())
                .param("input", actual.inputVersion()).param("refresh", UUID.randomUUID()).update() == 1;
    }

    public boolean completeImage(Job job, EmbeddingResult result, ImagePipeline expected) {
        ImagePipeline actual = new ImagePipeline(result.model(), result.revision(), result.encodingVersion());
        if (!expected.equals(actual)) throw new IllegalArgumentException("Unexpected image pipeline");
        return scoped(jdbc.sql("""
                UPDATE item_search_documents SET image_embedding=CAST(:vector AS vector),
                    image_status='READY', image_model=:model, image_revision=:revision,
                    image_encoding_version=:encoding, image_feature_generation=source_generation,
                    image_feature_hash=image_source_hash, image_embedded_at=now(), image_error=NULL, updated_at=now(),
                    feature_refresh_token=:refresh, feature_refresh_attempts=0, feature_refresh_next_at=now(), feature_refresh_error=NULL
                WHERE item_type=:type AND item_id=:id AND source_generation=:generation
                    AND lease_token=:lease AND active AND image_status='PROCESSING'
                """), job).param("vector", vectorLiteral(result.vector()))
                .param("model", actual.model()).param("revision", actual.revision())
                .param("encoding", actual.encodingVersion()).param("refresh", UUID.randomUUID()).update() == 1;
    }

    public void fail(Job job, Modality modality, int maxAttempts, long retryDelaySeconds, String errorCode) {
        if (errorCode == null || !errorCode.matches("[A-Z_]{1,80}")) throw new IllegalArgumentException("Invalid safe error code");
        String p = modality.column();
        scoped(jdbc.sql("""
                UPDATE item_search_documents SET
                    %1$s_status = CASE WHEN %1$s_attempts >= :max THEN 'FAILED' ELSE 'RETRY' END,
                    %1$s_error = :error,
                    %1$s_next_attempt_at = now() + (:delay * %1$s_attempts) * interval '1 second',
                    updated_at = now()
                WHERE item_type = :type AND item_id = :id AND source_generation = :generation
                    AND lease_token = :lease AND active AND %1$s_status = 'PROCESSING'
                """.formatted(p)), job)
                .param("max", maxAttempts).param("delay", retryDelaySeconds).param("error", errorCode).update();
    }

    public void release(Job job) {
        scoped(jdbc.sql("""
                UPDATE item_search_documents SET lease_token = NULL, lease_until = NULL
                WHERE item_type = :type AND item_id = :id AND source_generation = :generation AND lease_token = :lease
                """), job).update();
    }

    /** Claim is durable before delivery, so crashes consume a bounded attempt and retry after backoff. */
    public Optional<Refresh> claimRefresh(int maxAttempts, long retryDelaySeconds) {
        return jdbc.sql("""
                WITH candidate AS (
                    SELECT item_type,item_id FROM item_search_documents
                    WHERE active AND feature_refresh_token IS NOT NULL
                        AND feature_refresh_attempts < :max AND feature_refresh_next_at <= now()
                    ORDER BY feature_refresh_next_at,item_type,item_id FOR UPDATE SKIP LOCKED LIMIT 1
                )
                UPDATE item_search_documents d SET feature_refresh_attempts=feature_refresh_attempts+1,
                    feature_refresh_next_at=now()+(:delay*(feature_refresh_attempts+1))*interval '1 second'
                FROM candidate c WHERE d.item_type=c.item_type AND d.item_id=c.item_id
                RETURNING d.item_type,d.item_id,d.source_generation,d.feature_refresh_token,d.feature_refresh_attempts
                """).param("max",maxAttempts).param("delay",retryDelaySeconds)
                .query((rs,row)->new Refresh(new Key(ItemType.valueOf(rs.getString("item_type")),rs.getLong("item_id")),
                        rs.getLong("source_generation"),rs.getObject("feature_refresh_token",UUID.class),
                        rs.getInt("feature_refresh_attempts"))).optional();
    }

    /** An old notification cannot clear a newer completion or a concurrently reclaimed attempt. */
    public boolean acknowledgeRefresh(Refresh refresh) {
        return refreshScope(jdbc.sql("""
                UPDATE item_search_documents SET feature_refresh_token=NULL,feature_refresh_error=NULL
                WHERE item_type=:type AND item_id=:id AND source_generation=:generation
                    AND feature_refresh_token=:token AND feature_refresh_attempts=:attempt AND active
                """),refresh).update()==1;
    }

    public void failRefresh(Refresh refresh) {
        refreshScope(jdbc.sql("""
                UPDATE item_search_documents SET feature_refresh_error='MATCH_REFRESH_FAILED'
                WHERE item_type=:type AND item_id=:id AND source_generation=:generation
                    AND feature_refresh_token=:token AND feature_refresh_attempts=:attempt AND active
                """),refresh).update();
    }

    private JdbcClient.StatementSpec refreshScope(JdbcClient.StatementSpec sql, Refresh refresh) {
        return sql.param("type",refresh.key().type().name()).param("id",refresh.key().id())
                .param("generation",refresh.generation()).param("token",refresh.token()).param("attempt",refresh.attempt());
    }

    /** One SQL round trip for an entire source/candidate set; no vector space mixing. */
    public Map<Long, FeatureSnapshot> loadFeatures(ItemType type, Collection<Long> ids,
                                                  TextPipeline expectedText, ImagePipeline expectedImage) {
        if (ids.isEmpty()) return Map.of();
        var rows = jdbc.sql("""
                SELECT item_id, source_generation, normalized_tags::text, image_embedding::text,
                    text_status, text_feature_generation, text_source_hash, text_feature_hash,
                    text_model, text_revision, text_schema_version, text_normalization_version, text_input_version,
                    image_status, image_feature_generation, image_source_hash, image_feature_hash,
                    image_model, image_revision, image_encoding_version
                FROM item_search_documents WHERE item_type=:type AND item_id IN (:ids) AND active
                """).param("type", type.name()).param("ids", ids).query((rs, row) -> {
            long generation = rs.getLong("source_generation");
            TextPipeline textPipeline = new TextPipeline(rs.getString("text_model"), rs.getString("text_revision"),
                    rs.getString("text_schema_version"), rs.getString("text_normalization_version"), rs.getString("text_input_version"));
            ImagePipeline imagePipeline = new ImagePipeline(rs.getString("image_model"), rs.getString("image_revision"),
                    rs.getString("image_encoding_version"));
            boolean textReady = "READY".equals(rs.getString("text_status"))
                    && expectedText.equals(textPipeline) && rs.getLong("text_feature_generation") == generation
                    && rs.getString("text_source_hash").equals(rs.getString("text_feature_hash"));
            boolean imageReady = "READY".equals(rs.getString("image_status"))
                    && expectedImage.equals(imagePipeline) && rs.getLong("image_feature_generation") == generation
                    && java.util.Objects.equals(rs.getString("image_source_hash"), rs.getString("image_feature_hash"));
            Set<TextTag> tags = Set.of();
            Map<TextTag, Double> confidence = new java.util.HashMap<>();
            if (textReady) {
                var stored = json.readValue(rs.getString("normalized_tags"), new TypeReference<java.util.List<TextAttributesResult.Tag>>() {});
                tags = stored.stream().map(t -> new TextTag(t.attribute(), t.value())).collect(Collectors.toUnmodifiableSet());
                for (var t : stored) {
                    if (t.confidence() != null) confidence.merge(new TextTag(t.attribute(), t.value()), t.confidence(), Math::max);
                }
            }
            String vector = rs.getString("image_embedding");
            return Map.entry(rs.getLong("item_id"), new FeatureSnapshot(tags,
                    imageReady && vector != null ? parseVector(vector) : null,
                    textReady && !tags.isEmpty(), imageReady && vector != null, generation, textPipeline, imagePipeline, confidence));
        }).list();
        Map<Long, FeatureSnapshot> result = new LinkedHashMap<>();
        rows.forEach(row -> result.put(row.getKey(), row.getValue()));
        return Map.copyOf(result);
    }

    private JdbcClient.StatementSpec scoped(JdbcClient.StatementSpec sql, Job job) {
        return sql.param("type", job.key().type().name()).param("id", job.key().id())
                .param("generation", job.generation()).param("lease", job.lease());
    }

    static String vectorLiteral(double[] values) {
        if (values == null || values.length != 768) throw new IllegalArgumentException("Embedding must have 768 dimensions");
        double sumSquares = 0;
        for (double value : values) {
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite embedding");
            sumSquares += value * value;
        }
        if (!Double.isFinite(sumSquares) || Math.abs(Math.sqrt(sumSquares) - 1.0) > 0.001)
            throw new IllegalArgumentException("Embedding must have unit L2 norm");
        return Arrays.toString(values);
    }

    static double[] parseVector(String text) {
        double[] vector = Arrays.stream(text.substring(1, text.length() - 1).split(","))
                .mapToDouble(Double::parseDouble).toArray();
        vectorLiteral(vector);
        return vector;
    }
}
