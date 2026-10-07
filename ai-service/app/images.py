from __future__ import annotations

import io
import warnings
from typing import Tuple

from PIL import Image, ImageOps, UnidentifiedImageError

from app.errors import InvalidInputError, UnsupportedMediaError


ALLOWED_IMAGE_TYPES = {
    "image/jpeg": "JPEG",
    "image/png": "PNG",
    "image/webp": "WEBP",
}
def decode_and_normalize_image(
    data: bytes, content_type: str, max_pixels: int
) -> Tuple[Image.Image, str]:
    expected_format = ALLOWED_IMAGE_TYPES.get(content_type.lower())
    if expected_format is None:
        raise UnsupportedMediaError("Only JPEG, PNG, and WEBP images are supported.")

    try:
        with warnings.catch_warnings():
            warnings.simplefilter("error", Image.DecompressionBombWarning)
            with Image.open(io.BytesIO(data)) as opened:
                image_format = (opened.format or "").upper()
                # Pillow exposes gain-map JPEGs as MPO; use the primary JPEG frame.
                if image_format == "MPO":
                    image_format = "JPEG"
                if image_format != expected_format:
                    raise InvalidInputError(
                        "IMAGE_MIME_MISMATCH",
                        "Uploaded image bytes do not match the declared MIME type.",
                    )
                if opened.width * opened.height > max_pixels:
                    raise InvalidInputError(
                        "IMAGE_PIXEL_LIMIT_EXCEEDED",
                        "Image dimensions exceed the configured pixel limit.",
                    )
                # Inspect dimensions before allocating/decompressing all pixels.
                opened.load()
                normalized = ImageOps.exif_transpose(opened).convert("RGB").copy()
    except (InvalidInputError, UnsupportedMediaError):
        raise
    except (UnidentifiedImageError, OSError, ValueError, Image.DecompressionBombError, Image.DecompressionBombWarning) as exc:
        raise InvalidInputError("INVALID_IMAGE", "Uploaded file is not a valid image.") from exc
    return normalized, expected_format
