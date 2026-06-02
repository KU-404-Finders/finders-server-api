package com.finders.external.storage;

import java.util.Map;

final class StorageObjectKeys {

    private static final Map<String, String> EXTENSION_BY_CONTENT_TYPE = Map.of(
            "image/jpeg", ".jpg",
            "image/jpg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp"
    );

    private StorageObjectKeys() {
    }

    static String withExtension(String keyPrefix, String contentType) {
        return keyPrefix + EXTENSION_BY_CONTENT_TYPE.getOrDefault(contentType, "");
    }
}
