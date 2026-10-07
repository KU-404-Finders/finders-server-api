package com.finders.external.storage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;

import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class S3ObjectStorageServiceTest {
    private static final String KEY = "found-items/01234567-89ab-cdef-0123-456789abcdef.png";
    private static final String URL = "https://cdn.example.com/uploads/" + KEY;
    S3Client s3;
    S3ObjectStorageService storage;

    @BeforeEach
    void setup() {
        s3 = mock(S3Client.class);
        StorageProperties.S3 properties = new StorageProperties.S3();
        properties.setBucket("managed-uploads");
        properties.setPublicBaseUrl("https://cdn.example.com/uploads");
        storage = new S3ObjectStorageService(s3, properties);
    }

    @Test
    void usesConfiguredBucketBoundedStreamAndIfMatchWithoutFetchingPublicUrl() throws Exception {
        byte[] png = LocalObjectStorageServiceTest.png();
        stub(png, "image/png", png.length);
        assertThat(storage.readImage(URL, 1024).bytes()).containsExactly(png);
        ArgumentCaptor<GetObjectRequest> request = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(s3).getObject(request.capture());
        assertThat(request.getValue().bucket()).isEqualTo("managed-uploads");
        assertThat(request.getValue().key()).isEqualTo(KEY);
        assertThat(request.getValue().ifMatch()).isEqualTo("etag1");
        assertThat(request.getValue().range()).isEqualTo("bytes=0-1024");
    }

    @Test
    void rejectsUnownedUrlsAndOtherBucketKeysBeforeAnyNetworkAccess() {
        for (String url : new String[]{"https://cdn.example.com.evil/uploads/" + KEY,
                "https://cdn.example.com/uploads-evil/" + KEY,
                "https://cdn.example.com/uploads/../private.png", "https://cdn.example.com/uploads/private.png"}) {
            assertThatThrownBy(() -> storage.readImage(url, 1024)).isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(s3);
    }

    @Test
    void rejectsHeadOversizeBeforeGet() {
        when(s3.headObject(any(HeadObjectRequest.class))).thenReturn(
                HeadObjectResponse.builder().contentLength(1025L).eTag("etag1").build());
        assertThatThrownBy(() -> storage.readImage(URL, 1024)).isInstanceOf(IllegalArgumentException.class);
        verify(s3, never()).getObject(any(GetObjectRequest.class));
    }

    @Test
    void rejectsGetOversizeEvenIfHeadLiesOrRangeIsIgnored() throws Exception {
        stub(new byte[1025], "image/png", 10);
        assertThatThrownBy(() -> storage.readImage(URL, 1024)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsStoredMimeMismatchAndCorruption() throws Exception {
        byte[] png = LocalObjectStorageServiceTest.png();
        stub(png, "image/jpeg", png.length);
        assertThatThrownBy(() -> storage.readImage(URL, 1024)).isInstanceOf(IllegalArgumentException.class);
        stub(new byte[]{1, 2, 3}, "image/png", 3);
        assertThatThrownBy(() -> storage.readImage(URL, 1024)).isInstanceOf(IllegalArgumentException.class);
    }

    private void stub(byte[] bytes, String mime, long headSize) {
        when(s3.headObject(any(HeadObjectRequest.class))).thenReturn(
                HeadObjectResponse.builder().contentLength(headSize).eTag("etag1").build());
        when(s3.getObject(any(GetObjectRequest.class))).thenReturn(new ResponseInputStream<>(
                GetObjectResponse.builder().contentLength((long) bytes.length).contentType(mime).build(),
                AbortableInputStream.create(new ByteArrayInputStream(bytes))));
    }
}
