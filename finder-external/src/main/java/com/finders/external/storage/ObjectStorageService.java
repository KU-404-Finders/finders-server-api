package com.finders.external.storage;

public interface ObjectStorageService {

    /**
     * @param data        파일 바이너리
     * @param contentType MIME 타입 (image/jpeg 등)
     * @param keyPrefix   저장 경로 prefix (확장자 제외)
     * @return 클라이언트가 접근할 이미지 URL
     */
    String upload(byte[] data, String contentType, String keyPrefix);

    /**
     * {@link #upload}로 반환된 public URL에 해당하는 로컬 파일을 삭제합니다.
     * URL이 null/blank이거나 이 스토리지가 발급한 URL이 아니면 no-op.
     */
    void deleteIfExists(String publicUrl);

    /** Reads only images managed by this storage; never fetches arbitrary URLs. */
    StoredImage readImage(String publicUrl, long maxBytes);
}
