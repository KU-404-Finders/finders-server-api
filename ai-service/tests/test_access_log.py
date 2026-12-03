import io
import logging

import pytest
from fastapi.testclient import TestClient
from PIL import Image

from app.access_log import LOGGER_NAME, configure_logging
from app.main import create_app
from app.settings import Settings
from tests.conftest import StubImage, StubText


@pytest.fixture
def logs(caplog):
    caplog.set_level(logging.INFO, logger=LOGGER_NAME)
    return caplog


def messages(caplog):
    return [record.getMessage() for record in caplog.records if record.name == LOGGER_NAME]


def png_bytes():
    out = io.BytesIO()
    Image.new("RGB", (12, 8), "red").save(out, format="PNG")
    return out.getvalue()


def test_startup_reports_each_loaded_model(logs):
    with TestClient(create_app(Settings(_env_file=None), StubText(), StubImage())):
        pass
    lines = messages(logs)
    assert any(line.startswith("textAttributes 모델 준비 완료 model=") for line in lines)
    assert any(line.startswith("imageEmbedding 모델 준비 완료 model=") for line in lines)


def test_text_request_logs_counts_without_content(client, logs):
    assert client.post("/v1/attributes/text", json={"texts": ["검정 지갑 비밀메모", "키링"]}).status_code == 200
    lines = messages(logs)
    assert any(line.startswith("텍스트 속성 추출 완료 texts=2 entities=2 tags=2 attributes=object ")
               for line in lines)
    access = [line for line in lines if line.startswith("HTTP POST /v1/attributes/text 200 ")]
    assert len(access) == 1 and access[0].endswith("ms")
    assert not any("비밀메모" in line or "키링" in line for line in lines)


def test_image_request_logs_embedding_summary(client, logs):
    response = client.post("/v1/embeddings/image", files={"file": ("a.png", png_bytes(), "image/png")})
    assert response.status_code == 200
    lines = messages(logs)
    assert any(line.startswith("이미지 임베딩 생성 완료 type=image/png bytes=") and " dimension=768 " in line
               for line in lines)
    assert any(line.startswith("HTTP POST /v1/embeddings/image 200 ") for line in lines)


def test_rejected_request_is_a_warning_with_error_code(client, logs):
    response = client.post("/v1/embeddings/image", files={"file": ("a.gif", b"GIF89a", "image/gif")})
    assert response.status_code == 415
    warnings = [record.getMessage() for record in logs.records
                if record.name == LOGGER_NAME and record.levelno == logging.WARNING]
    assert "요청 처리 실패 code=UNSUPPORTED_MEDIA_TYPE status=415" in warnings
    assert any(line.startswith("HTTP POST /v1/embeddings/image 415 ") for line in warnings)


def test_health_checks_are_not_logged(client, logs):
    assert client.get("/health/live").status_code == 200
    assert client.get("/health/ready").status_code == 200
    assert not any(line.startswith("HTTP ") for line in messages(logs))


def test_configure_logging_adds_one_stdout_handler():
    logger = configure_logging()
    configure_logging()
    assert len([h for h in logger.handlers if getattr(h, "finders_ai_handler", False)]) == 1
    assert logger.level == logging.INFO
