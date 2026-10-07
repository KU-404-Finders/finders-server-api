package com.finders.domain.embedding.domain;

import java.util.UUID;

public final class ItemEmbedding {
    private ItemEmbedding() { }

    public enum ItemType { LOST, FOUND }
    public enum Modality {
        TEXT("text"), IMAGE("image");
        private final String column;
        Modality(String column) { this.column = column; }
        public String column() { return column; }
    }

    public record Key(ItemType type, long id) {
        public Key {
            if (type == null || id <= 0) throw new IllegalArgumentException("Invalid item key");
        }
    }

    public record Refresh(Key key, long generation, UUID token, int attempt) { }

    public record Job(Key key, long generation, UUID lease, String text, String imageUrl,
                      boolean textRequested, boolean imageRequested) { }
}
