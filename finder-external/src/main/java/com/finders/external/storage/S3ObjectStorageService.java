package com.finders.external.storage;

import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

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
