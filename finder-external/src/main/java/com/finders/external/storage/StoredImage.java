package com.finders.external.storage;

/** Original bytes (including EXIF) and the MIME type validated from the image contents. */
public record StoredImage(byte[] bytes, String contentType) {
    public StoredImage { bytes = bytes.clone(); }
    @Override public byte[] bytes() { return bytes.clone(); }
}
