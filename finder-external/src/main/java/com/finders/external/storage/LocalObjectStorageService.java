package com.finders.external.storage;

import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

@RequiredArgsConstructor
public class LocalObjectStorageService implements ObjectStorageService {

    private static final Map<String, String> EXTENSION_BY_CONTENT_TYPE = Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp"
    );

    private final StorageProperties.Local properties;

    @Override
    public String upload(byte[] data, String contentType, String keyPrefix) {
        String extension = EXTENSION_BY_CONTENT_TYPE.getOrDefault(contentType, "");
        String objectKey = keyPrefix + extension;

        Path basePath = Paths.get(properties.getBasePath()).toAbsolutePath().normalize();
        Path targetPath = basePath.resolve(objectKey).normalize();

        // path traversal 방지: basePath 밖으로 저장 못 하게
        if (!targetPath.startsWith(basePath)) {
            throw new IllegalArgumentException("잘못된 저장 경로입니다.");
        }

        try {
            Files.createDirectories(targetPath.getParent());
            Files.write(targetPath, data);
        } catch (IOException e) {
            throw new IllegalStateException("이미지 저장에 실패했습니다.", e);
        }

        String publicBaseUrl = properties.getPublicBaseUrl().replaceAll("/$", "");
        return publicBaseUrl + "/" + objectKey.replace("\\", "/");
    }
}