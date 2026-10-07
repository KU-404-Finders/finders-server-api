"""Opt-in tests. Model caches must already exist; no downloads or DB access."""
import io
import math
import os

import pytest
from fastapi.testclient import TestClient
from PIL import Image

from app.constants import IMAGE_REVISION, TEXT_REVISION
from app.main import create_app
from app.settings import Settings


pytestmark = [pytest.mark.real_models, pytest.mark.skipif(
    os.environ.get("RUN_REAL_MODELS") != "1", reason="Requires explicit opt-in and both pinned local snapshots")]


def test_real_models_ready_batch_order_and_image_contract():
    settings = Settings(_env_file=None, model_local_files_only=True)
    with TestClient(create_app(settings)) as client:
        readiness = client.get("/health/ready")
        assert readiness.status_code == 200, readiness.text
        inputs = ["검정 가죽 지갑\n검은색 지갑에 작은 흠집이 있습니다.", "흰색 에어팟\n흰색 케이스에 파란 스티커가 붙어 있습니다."]
        batch = client.post("/v1/attributes/text", json={"texts": inputs})
        assert batch.status_code == 200, batch.text
        assert batch.json()["revision"] == TEXT_REVISION
        assert len(batch.json()["results"]) == 2
        for index, source in enumerate(inputs):
            single = client.post("/v1/attributes/text", json={"texts": [source]})
            assert single.status_code == 200
            assert single.json()["results"][0] == batch.json()["results"][index]
            result = single.json()["results"][0]
            assert result["raw_entities"] and result["normalized_tags"]
            for entity in result["raw_entities"]:
                assert source[entity["start"]:entity["end"]] == entity["text"]
            assert len({(row["attribute"], row["value"]) for row in result["normalized_tags"]}) == len(result["normalized_tags"])
        data = io.BytesIO()
        Image.new("RGB", (300, 150), (35, 90, 190)).save(data, format="PNG")
        response = client.post("/v1/embeddings/image", files={"file": ("fixture.png", data.getvalue(), "image/png")})
        assert response.status_code == 200, response.text
        body = response.json()
        assert body["revision"] == IMAGE_REVISION
        assert body["dimension"] == len(body["embedding"]) == 768
        assert all(math.isfinite(value) for value in body["embedding"])
        assert math.hypot(*body["embedding"]) == pytest.approx(1, abs=1e-6)
