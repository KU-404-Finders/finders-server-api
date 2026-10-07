import pytest
from fastapi.testclient import TestClient

from app.constants import (
    IMAGE_ENCODING_VERSION, IMAGE_MODEL, IMAGE_REVISION, INPUT_VERSION,
    NORMALIZATION_VERSION, SCHEMA_VERSION, TEXT_MODEL, TEXT_REVISION,
)
from app.main import create_app
from app.settings import Settings


class StubText:
    model, revision = TEXT_MODEL, TEXT_REVISION
    schema_version, normalization_version, input_version = SCHEMA_VERSION, NORMALIZATION_VERSION, INPUT_VERSION
    ready, readiness_reason = True, None

    def load(self):
        pass

    def extract(self, texts):
        return [{"raw_entities": [{"label": "object", "text": text, "start": 0, "end": len(text), "confidence": 0.75}],
                 "normalized_tags": [{"attribute": "object", "value": text}]} for text in texts]


class StubImage:
    model, revision, encoding_version = IMAGE_MODEL, IMAGE_REVISION, IMAGE_ENCODING_VERSION
    ready, readiness_reason = True, None

    def load(self):
        pass

    def embed(self, image):
        assert image.mode == "RGB"
        return [1.0] + [0.0] * 767


@pytest.fixture
def client():
    with TestClient(create_app(Settings(_env_file=None), StubText(), StubImage())) as value:
        yield value
