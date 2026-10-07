import io

import pytest
from PIL import Image

from app.errors import InvalidInputError
from app.images import decode_and_normalize_image


def test_exif_transpose_before_rgb_conversion():
    picture = Image.new("RGB", (20, 10), "blue")
    exif = picture.getexif()
    exif[274] = 6
    data = io.BytesIO()
    picture.save(data, format="JPEG", exif=exif)
    normalized, format = decode_and_normalize_image(data.getvalue(), "image/jpeg", 1000)
    assert normalized.size == (10, 20)
    assert normalized.mode == "RGB" and format == "JPEG"


def test_pixel_limit_checks_before_loading():
    data = io.BytesIO()
    Image.new("RGB", (30, 30)).save(data, format="PNG")
    with pytest.raises(InvalidInputError, match="pixel limit"):
        decode_and_normalize_image(data.getvalue(), "image/png", 500)
