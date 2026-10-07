import io

import pytest
from fastapi.testclient import TestClient
from PIL import Image

from app.constants import NORMALIZATION_VERSION, TEXT_REVISION
from app.errors import ModelUnavailableError
from app.main import create_app
from app.settings import Settings
from tests.conftest import StubImage, StubText


def image_bytes(format="PNG"):
    out = io.BytesIO()
    Image.new("RGBA" if format == "PNG" else "RGB", (12, 8), "red").save(out, format=format)
    return out.getvalue()


def test_batch_order_metadata_and_unicode_spans(client):
    response = client.post("/v1/attributes/text", json={"texts": ["가방 👜", "키링"]})
    assert response.status_code == 200
    body = response.json()
    assert body["revision"] == TEXT_REVISION
    assert body["normalization_version"] == NORMALIZATION_VERSION
    assert body["schema_version"] == "physical-attributes-v1"
    assert body["input_version"] == "title-newline-content-v1"
    assert [row["raw_entities"][0]["text"] for row in body["results"]] == ["가방 👜", "키링"]
    assert body["results"][0]["raw_entities"][0]["end"] == 4
    assert client.get("/health/ready").status_code == 200


@pytest.mark.parametrize("body", [{"texts": []}, {"texts": [" "]}, {"texts": [23]}, {"texts": [None]}, {"texts": "abc"}, {"texts": ["x"], "mode": "QUERY"}])
def test_invalid_text_request_does_not_echo_content(client, body):
    response = client.post("/v1/attributes/text", json=body)
    assert response.status_code == 422
    assert response.json() == {"error": {"code": "INVALID_REQUEST", "message": "Request validation failed."}}


def test_batch_and_character_limits():
    with TestClient(create_app(Settings(_env_file=None, max_text_batch_size=1, max_text_characters=4), StubText(), StubImage())) as client:
        assert client.post("/v1/attributes/text", json={"texts": ["a", "b"]}).json()["error"]["code"] == "TEXT_BATCH_TOO_LARGE"
        assert client.post("/v1/attributes/text", json={"texts": ["12345"]}).json()["error"]["code"] == "TEXT_TOO_LONG"


def test_empty_extraction_is_success_not_failure():
    class EmptyText(StubText):
        def extract(self, texts):
            return [{"raw_entities": [], "normalized_tags": []} for _ in texts]
    with TestClient(create_app(Settings(_env_file=None), EmptyText(), StubImage())) as client:
        response = client.post("/v1/attributes/text", json={"texts": ["안녕하세요"]})
        assert response.status_code == 200
        assert response.json()["results"] == [{"raw_entities": [], "normalized_tags": []}]


def test_failed_modality_preserves_liveness_and_other_modality():
    class FailedText(StubText):
        ready, readiness_reason = False, "LOAD_FAILED"

        def load(self):
            raise ModelUnavailableError("Text unavailable")

        def extract(self, texts):
            raise ModelUnavailableError("Text unavailable")
    with TestClient(create_app(Settings(_env_file=None), FailedText(), StubImage())) as client:
        assert client.get("/health/live").status_code == 200
        ready = client.get("/health/ready")
        assert ready.status_code == 503
        assert ready.json()["components"]["textAttributes"]["reason"] == "LOAD_FAILED"
        assert ready.json()["components"]["imageEmbedding"]["ready"] is True
        assert client.post("/v1/attributes/text", json={"texts": ["지갑"]}).status_code == 503
        assert client.post("/v1/embeddings/image", files={"file": ("photo.png", image_bytes(), "image/png")}).status_code == 200


def test_image_contract_and_multipart_field(client):
    response = client.post("/v1/embeddings/image", files={"file": ("photo.png", image_bytes(), "image/png")})
    assert response.status_code == 200
    body = response.json()
    assert body["dimension"] == len(body["embedding"]) == 768
    assert body["encoding_version"] == "dinov2-exif-rgb-bit224-cls-l2-v1"
    assert client.post("/v1/embeddings/image", files={"image": ("photo.png", image_bytes(), "image/png")}).status_code == 422


@pytest.mark.parametrize("data,mime,status", [(b"not an image", "image/jpeg", 422), (b"abc", "text/plain", 415), (image_bytes(), "image/jpeg", 422)])
def test_image_rejects_invalid_bytes_or_mime(client, data, mime, status):
    assert client.post("/v1/embeddings/image", files={"file": ("file", data, mime)}).status_code == status


def test_upload_byte_limit():
    with TestClient(create_app(Settings(_env_file=None, max_image_bytes=16), StubText(), StubImage())) as client:
        response = client.post("/v1/embeddings/image", files={"file": ("photo.png", image_bytes(), "image/png")})
        assert response.status_code == 413
        response = client.post("/v1/attributes/text", content=b"x", headers={"content-length": "999999999"})
        assert response.status_code == 413
