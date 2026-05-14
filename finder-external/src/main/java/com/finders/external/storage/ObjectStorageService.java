package com.finders.external.storage;

public interface ObjectStorageService {

    /**
     * @param data        파일 바이너리
     * @param contentType MIME 타입 (image/jpeg 등)
     * @param keyPrefix   저장 경로 prefix (확장자 제외)
     * @return 클라이언트가 접근할 이미지 URL
     */
    String upload(byte[] data, String contentType, String keyPrefix);
}
