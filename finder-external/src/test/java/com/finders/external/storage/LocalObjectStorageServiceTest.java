package com.finders.external.storage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalObjectStorageServiceTest {
    @TempDir Path tempDir;
    LocalObjectStorageService storage;
    Path uploads;

    @BeforeEach
    void setup() throws Exception {
        uploads = Files.createDirectory(tempDir.resolve("uploads")).toRealPath();
        StorageProperties.Local properties = new StorageProperties.Local();
        properties.setBasePath(uploads.toString());
        properties.setPublicBaseUrl("http://localhost:8080/uploads");
        storage = new LocalObjectStorageService(properties);
    }

    @Test
    void readsOriginalValidatedBytesAndActualTypeWithSizeLimit() throws Exception {
        byte[] png = png();
        String url = storage.upload(png, "image/png", key());
        StoredImage image = storage.readImage(url, png.length);
        assertThat(image.bytes()).containsExactly(png);
        assertThat(image.contentType()).isEqualTo("image/png");
        assertThatThrownBy(() -> storage.readImage(url, png.length - 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.readImage(url, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.readImage(url, StoredImageValidator.MAX_BYTES + 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptsActualWebpUsingRegisteredImageIoReader() {
        // Synthetic 2x2 lossless image, containing no user photo or labels.
        byte[] webp = java.util.Base64.getDecoder().decode("UklGRh4AAABXRUJQVlA4TBEAAAAvAUAAAAdQlP5Vq/+BiOh/AAA=");
        String url = storage.upload(webp, "image/webp", key());
        StoredImage result = storage.readImage(url, 1024);
        assertThat(result.contentType()).isEqualTo("image/webp");
        assertThat(result.bytes()).containsExactly(webp);
    }

    @Test
    void rejectsUnownedURLsTraversalEncodedPathsAndNonManagedKeys() {
        for (String url : new String[]{"https://example.com/a.png", "http://localhost:8080/uploads.evil/a.png",
                "http://localhost:8080/uploads/../secret.png", "http://localhost:8080/uploads/%2e%2e/secret.png",
                "http://localhost:8080/uploads/found-items/secret.png", "file:///tmp/a.png",
                "http://localhost:8080/uploads/found-items/" + UUID.randomUUID() + ".png?url=x",
                "http://localhost:8080/uploads/found-items/" + UUID.randomUUID() + ".png#x"}) {
            assertThatThrownBy(() -> storage.readImage(url, 1024)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void rejectsCorruptionAndMimeExtensionMismatch() throws Exception {
        String invalid = storage.upload(new byte[]{1, 2, 3}, "image/png", key());
        assertThatThrownBy(() -> storage.readImage(invalid, 1024)).isInstanceOf(IllegalArgumentException.class);
        String mismatch = storage.upload(png(), "image/jpeg", key());
        assertThatThrownBy(() -> storage.readImage(mismatch, 1024)).isInstanceOf(IllegalArgumentException.class);
        byte[] truncated = java.util.Arrays.copyOf(png(), 24);
        String truncatedUrl = storage.upload(truncated, "image/png", key());
        assertThatThrownBy(() -> storage.readImage(truncatedUrl, 1024)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsFileAndParentDirectorySymlinks() throws Exception {
        Path outside = Files.write(tempDir.resolve("private.png"), png());
        Files.createDirectories(uploads.resolve("found-items"));
        String filename = UUID.randomUUID() + ".png";
        Files.createSymbolicLink(uploads.resolve("found-items").resolve(filename), outside);
        assertThatThrownBy(() -> storage.readImage("http://localhost:8080/uploads/found-items/" + filename, 1024))
                .isInstanceOfAny(IllegalArgumentException.class, IllegalStateException.class);

        Path outsideDir = Files.createDirectory(tempDir.resolve("outside"));
        Files.write(outsideDir.resolve(filename), png());
        Files.createSymbolicLink(uploads.resolve("lost-items"), outsideDir);
        assertThatThrownBy(() -> storage.readImage("http://localhost:8080/uploads/lost-items/" + filename, 1024))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsSymlinkStorageRootAndSymlinkAncestorOfStorageRoot() throws Exception {
        String url = storage.upload(png(), "image/png", key());
        Path alias = tempDir.resolve("alias");
        Files.createSymbolicLink(alias, uploads);
        StorageProperties.Local properties = new StorageProperties.Local();
        properties.setBasePath(alias.toString());
        properties.setPublicBaseUrl("http://localhost:8080/uploads");
        assertThatThrownBy(() -> new LocalObjectStorageService(properties).readImage(url, 1024))
                .isInstanceOf(IllegalStateException.class);

        Path parentAlias = tempDir.resolve("parent-alias");
        Files.createSymbolicLink(parentAlias, uploads.getParent());
        properties.setBasePath(parentAlias.resolve("uploads").toString());
        assertThatThrownBy(() -> new LocalObjectStorageService(properties).readImage(url, 1024))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsOversizedDimensionsBeforeDecode() throws Exception {
        byte[] png = png();
        // PNG IHDR width at byte 16; decoder reads header before allocating pixel storage.
        java.nio.ByteBuffer.wrap(png).putInt(16, 40_000_001);
        String url = storage.upload(png, "image/png", key());
        assertThatThrownBy(() -> storage.readImage(url, 1024)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "FINDERS_REFERENCE_IMAGE_DIR", matches = ".+")
    void actualSevenReferenceJpegsIncludingIphoneGainMapsAreAccepted() throws Exception {
        Path directory = Path.of(System.getenv("FINDERS_REFERENCE_IMAGE_DIR"));
        try (var files = Files.list(directory)) {
            var images = files.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".jpg")).toList();
            assertThat(images).hasSize(7);
            for (Path image : images) {
                byte[] original = Files.readAllBytes(image);
                String url = storage.upload(original, "image/jpeg", key());
                assertThat(storage.readImage(url, StoredImageValidator.MAX_BYTES).bytes()).containsExactly(original);
            }
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "FINDERS_REFERENCE_WEBP_FILE", matches = ".+")
    void actualReferenceWebpIsDecodedWithoutChangingItsBytes() throws Exception {
        byte[] original = Files.readAllBytes(Path.of(System.getenv("FINDERS_REFERENCE_WEBP_FILE")));
        String url = storage.upload(original, "image/webp", key());
        StoredImage result = storage.readImage(url, StoredImageValidator.MAX_BYTES);
        assertThat(result.contentType()).isEqualTo("image/webp");
        assertThat(result.bytes()).containsExactly(original);
    }

    static byte[] png() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return bytes.toByteArray();
    }

    private static String key() { return "found-items/" + UUID.randomUUID(); }
}
