package com.finders.external.storage;

import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Set;
@RequiredArgsConstructor
public class LocalObjectStorageService implements ObjectStorageService {

    private final StorageProperties.Local properties;

    @Override
    public String upload(byte[] data, String contentType, String keyPrefix) {
        String objectKey = StorageObjectKeys.withExtension(keyPrefix, contentType);

        Path basePath = Paths.get(properties.getBasePath()).toAbsolutePath().normalize();
        Path targetPath = basePath.resolve(objectKey).normalize();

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

    @Override
    public void deleteIfExists(String publicUrl) {
        if (publicUrl == null || publicUrl.isBlank()) {
            return;
        }

        String publicBaseUrl = properties.getPublicBaseUrl().replaceAll("/$", "");
        if (!publicUrl.startsWith(publicBaseUrl)) {
            return;
        }

        String objectKey = publicUrl.substring(publicBaseUrl.length());
        if (objectKey.startsWith("/")) {
            objectKey = objectKey.substring(1);
        }
        if (objectKey.isBlank()) {
            return;
        }

        Path basePath = Paths.get(properties.getBasePath()).toAbsolutePath().normalize();
        Path targetPath = basePath.resolve(objectKey).normalize();

        if (!targetPath.startsWith(basePath)) {
            return;
        }

        try {
            Files.deleteIfExists(targetPath);
        } catch (IOException e) {
            throw new IllegalStateException("이미지 삭제에 실패했습니다.", e);
        }
    }

    @Override
    public StoredImage readImage(String publicUrl, long maxBytes) {
        StoredImageValidator.validateLimit(maxBytes);
        String key = StorageObjectKeys.ownedImageKey(publicUrl, properties.getPublicBaseUrl());
        Path base = Paths.get(properties.getBasePath()).toAbsolutePath().normalize();
        try {
            // Start at the filesystem root, not base.toRealPath(): resolving base first creates
            // a symlink-replacement race. Every configured path component is opened NOFOLLOW.
            // On macOS configure canonical /private/tmp or /private/var paths, not OS aliases.
            try (DirectoryStream<Path> root = Files.newDirectoryStream(base.getRoot())) {
                if (!(root instanceof SecureDirectoryStream<Path> secureRoot)) {
                    byte[] bytes = com.sun.jna.Platform.isLinux()
                            ? LinuxAnchoredImageReader.read(base.resolve(key), maxBytes)
                            : MacAnchoredImageReader.read(base.resolve(key), maxBytes);
                    return StoredImageValidator.validate(bytes, key, null);
                }
                return readAnchored(secureRoot, base.resolve(key), 0, key, maxBytes);
            }
        } catch (IOException e) {
            throw new IllegalStateException("저장소 안의 이미지를 안전하게 읽을 수 없습니다.", e);
        }
    }

    private StoredImage readAnchored(SecureDirectoryStream<Path> directory, Path path, int component,
                                     String key, long maxBytes) throws IOException {
        Path name = path.getName(component);
        if (component < path.getNameCount() - 1) {
            try (SecureDirectoryStream<Path> child = directory.newDirectoryStream(name, LinkOption.NOFOLLOW_LINKS)) {
                return readAnchored(child, path, component + 1, key, maxBytes);
            }
        }
        BasicFileAttributes attrs = directory.getFileAttributeView(name,
                BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).readAttributes();
        if (!attrs.isRegularFile() || attrs.size() <= 0 || attrs.size() > maxBytes) {
            throw new IllegalArgumentException("이미지가 일반 파일이 아니거나 허용 크기를 초과합니다.");
        }
        try (SeekableByteChannel channel = directory.newByteChannel(name,
                Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS));
             InputStream input = Channels.newInputStream(channel)) {
            return StoredImageValidator.validate(StoredImageValidator.readBounded(input, maxBytes), key, null);
        }
    }
}
