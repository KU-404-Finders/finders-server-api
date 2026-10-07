package com.finders.external.storage;

import java.util.Map;
import java.util.regex.Pattern;

final class StorageObjectKeys {

    // The application generates exactly these keys; public URLs are never downloaded.
    private static final Pattern MANAGED_IMAGE = Pattern.compile(
            "(?:lost-items|found-items)/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.(?:jpg|png|webp)");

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

    static String ownedImageKey(String publicUrl, String publicBaseUrl) {
        if (publicBaseUrl == null || publicBaseUrl.isBlank() || publicUrl == null) {
            throw new IllegalArgumentException("저장소 이미지 URL이 필요합니다.");
        }
        String prefix = publicBaseUrl.replaceAll("/+$", "") + "/";
        if (!publicUrl.startsWith(prefix)) {
            throw new IllegalArgumentException("이 저장소가 발급한 이미지 URL이 아닙니다.");
        }
        String key = publicUrl.substring(prefix.length());
        if (!MANAGED_IMAGE.matcher(key).matches()) {
            throw new IllegalArgumentException("허용하지 않는 이미지 저장소 키입니다.");
        }
        return key;
    }

    static String imageContentType(String key) {
        if (key.endsWith(".jpg")) return "image/jpeg";
        if (key.endsWith(".png")) return "image/png";
        if (key.endsWith(".webp")) return "image/webp";
        throw new IllegalArgumentException("지원하지 않는 이미지 확장자입니다.");
    }
}
