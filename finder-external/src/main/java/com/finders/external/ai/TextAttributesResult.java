package com.finders.external.ai;

import java.util.List;
import java.util.Set;

/** GLiNER entities stay auditable; only cleaned attribute/value pairs participate in matching. */
public record TextAttributesResult(String model, String revision, String schemaVersion,
        String normalizationVersion, String inputVersion, List<Entity> rawEntities, List<Tag> normalizedTags) {
    public static final Set<String> ATTRIBUTES = Set.of("object", "brand", "model", "color", "material",
            "marking", "shape", "damage", "part", "count", "connectivity", "function", "contents");
    public TextAttributesResult {
        for (String metadata : new String[]{model, revision, schemaVersion, normalizationVersion, inputVersion}) {
            if (metadata == null || metadata.isBlank()) throw new IllegalArgumentException("Incomplete text pipeline");
        }
        if (rawEntities == null || normalizedTags == null || rawEntities.size() > 2048 || normalizedTags.size() > 2048)
            throw new IllegalArgumentException("Invalid entity/tag collection");
        rawEntities = List.copyOf(rawEntities);
        normalizedTags = List.copyOf(normalizedTags);
        if (normalizedTags.stream().distinct().count() != normalizedTags.size())
            throw new IllegalArgumentException("Cleaned tags must be unique");
    }
    public record Entity(String label, String text, int start, int end, double confidence) {
        public Entity {
            if (!ATTRIBUTES.contains(label == null ? "" : label) || text == null || text.isBlank()
                    || start < 0 || end <= start || !Double.isFinite(confidence) || confidence < 0 || confidence > 1)
                throw new IllegalArgumentException("Invalid raw entity");
        }
    }
    public record Tag(String attribute, String value) {
        public Tag {
            if (!ATTRIBUTES.contains(attribute == null ? "" : attribute) || value == null || value.isBlank()
                    || value.length() > 2000 || !value.equals(value.strip()))
                throw new IllegalArgumentException("Invalid normalized tag");
        }
    }
}
