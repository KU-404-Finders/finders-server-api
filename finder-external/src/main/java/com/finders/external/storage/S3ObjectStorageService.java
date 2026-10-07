package com.finders.external.storage;

import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;

@RequiredArgsConstructor
public class S3ObjectStorageService implements ObjectStorageService {

    private final S3Client s3Client;
    private final StorageProperties.S3 properties;

    @Override
    public String upload(byte[] data, String contentType, String keyPrefix) {
        String objectKey = StorageObjectKeys.withExtension(keyPrefix, contentType);

        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(properties.getBucket())
                .key(objectKey)
                .contentType(contentType)
                .build();

        try {
            s3Client.putObject(request, RequestBody.fromBytes(data));
        } catch (S3Exception e) {
            throw new IllegalStateException("이미지 저장에 실패했습니다.", e);
        }

        return buildPublicUrl(objectKey);
    }

    @Override
    public void deleteIfExists(String publicUrl) {
        String objectKey = extractObjectKey(publicUrl);
        if (objectKey == null) {
            return;
        }

        DeleteObjectRequest request = DeleteObjectRequest.builder()
                .bucket(properties.getBucket())
                .key(objectKey)
                .build();

        try {
            s3Client.deleteObject(request);
        } catch (S3Exception e) {
            throw new IllegalStateException("이미지 삭제에 실패했습니다.", e);
        }
    }

    @Override
    public StoredImage readImage(String publicUrl, long maxBytes) {
        StoredImageValidator.validateLimit(maxBytes);
        String key = StorageObjectKeys.ownedImageKey(publicUrl, properties.getPublicBaseUrl());
        try {
            HeadObjectResponse head = s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(properties.getBucket()).key(key).build());
            if (head.contentLength() == null || head.contentLength() <= 0 || head.contentLength() > maxBytes) {
                throw new IllegalArgumentException("이미지가 비어 있거나 허용된 크기를 초과합니다.");
            }
            if (head.eTag() == null || head.eTag().isBlank()) {
                throw new IllegalStateException("이미지 객체 버전을 확인할 수 없습니다.");
            }
            // If-Match prevents a HEAD/GET replacement race; range plus bounded stream limits
            // memory even for a server that ignores Range. No URL is passed to an HTTP client.
            try (ResponseInputStream<GetObjectResponse> input = s3Client.getObject(GetObjectRequest.builder()
                    .bucket(properties.getBucket()).key(key).ifMatch(head.eTag())
                    .range("bytes=0-" + maxBytes).build())) {
                try {
                    byte[] bytes = StoredImageValidator.readBounded(input, maxBytes);
                    if (bytes.length != head.contentLength()) {
                        throw new IllegalArgumentException("이미지 객체 크기가 읽는 중 변경되었습니다.");
                    }
                    return StoredImageValidator.validate(bytes, key, input.response().contentType());
                } finally {
                    // Apache-backed S3 streams otherwise drain unread oversized bodies on close.
                    input.abort();
                }
            }
        } catch (S3Exception | IOException e) {
            throw new IllegalStateException("저장된 S3 이미지를 읽을 수 없습니다.", e);
        }
    }

    private String buildPublicUrl(String objectKey) {
        String publicBaseUrl = properties.getPublicBaseUrl().replaceAll("/$", "");
        return publicBaseUrl + "/" + objectKey.replace("\\", "/");
    }

    private String extractObjectKey(String publicUrl) {
        if (publicUrl == null || publicUrl.isBlank()) {
            return null;
        }

        String publicBaseUrl = properties.getPublicBaseUrl().replaceAll("/$", "");
        if (!publicUrl.startsWith(publicBaseUrl)) {
            return null;
        }

        String objectKey = publicUrl.substring(publicBaseUrl.length());
        if (objectKey.startsWith("/")) {
            objectKey = objectKey.substring(1);
        }
        return objectKey.isBlank() ? null : objectKey;
    }
}
