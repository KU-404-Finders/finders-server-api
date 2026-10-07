package com.finders.external.storage;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

final class StoredImageValidator {
    static final long MAX_BYTES = 10L * 1024 * 1024;
    static final long MAX_PIXELS = 40_000_000;

    private StoredImageValidator() { }

    static void validateLimit(long maxBytes) {
        if (maxBytes <= 0 || maxBytes > MAX_BYTES) {
            throw new IllegalArgumentException("이미지 읽기 제한은 1바이트 이상 10MiB 이하여야 합니다.");
        }
    }

    static byte[] readBounded(InputStream input, long maxBytes) throws IOException {
        validateLimit(maxBytes);
        byte[] bytes = input.readNBytes((int) maxBytes + 1);
        if (bytes.length == 0 || bytes.length > maxBytes) {
            throw new IllegalArgumentException("이미지가 비어 있거나 허용된 크기를 초과합니다.");
        }
        return bytes;
    }

    static StoredImage validate(byte[] bytes, String key, String declaredType) {
        String expected = StorageObjectKeys.imageContentType(key);
        if (declaredType != null && !expected.equals(normalizeMime(declaredType))) {
            throw new IllegalArgumentException("이미지 확장자와 저장된 MIME 형식이 다릅니다.");
        }
        try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IllegalArgumentException("지원하지 않거나 손상된 이미지입니다.");
            ImageReader reader = readers.next();
            try {
                String actual = switch (reader.getFormatName().toLowerCase(Locale.ROOT)) {
                    case "jpg", "jpeg" -> "image/jpeg";
                    case "png" -> "image/png";
                    case "webp" -> "image/webp";
                    default -> throw new IllegalArgumentException("지원하지 않는 실제 이미지 형식입니다.");
                };
                if (!actual.equals(expected)) {
                    throw new IllegalArgumentException("이미지 확장자/MIME와 실제 이미지 형식이 다릅니다.");
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > MAX_PIXELS) {
                    throw new IllegalArgumentException("이미지 픽셀 수가 허용 범위를 초과합니다.");
                }
                AtomicBoolean damaged = new AtomicBoolean();
                reader.addIIOReadWarningListener((source, warning) -> damaged.set(true));
                if (reader.read(0) == null || damaged.get()) {
                    throw new IllegalArgumentException("손상된 이미지입니다.");
                }
                return new StoredImage(bytes, actual);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("손상된 이미지를 읽을 수 없습니다.", e);
        }
    }

    private static String normalizeMime(String value) {
        String mime = value.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
        return "image/jpg".equals(mime) ? "image/jpeg" : mime;
    }
}
