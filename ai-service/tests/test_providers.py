from types import SimpleNamespace

import pytest

from app.errors import InvalidInputError, ModelUnavailableError
from app.providers import ModelProvider, TextAttributeProvider, validate_entities
from app.settings import Settings
from app.vectors import validate_vector


def test_source_spans_and_label_validation():
    row = {"text": "지갑", "start": 2, "end": 4, "confidence": 0.75}
    assert validate_entities({"entities": {"사물": [row]}}, "👜 지갑")[0]["label"] == "object"
    for broken in ({**row, "end": 5}, {**row, "confidence": float("nan")}, {**row, "start": True}):
        with pytest.raises(ValueError):
            validate_entities({"entities": {"사물": [broken]}}, "👜 지갑")
    with pytest.raises(ValueError):
        validate_entities({"entities": {"unknown": []}}, "지갑")


def test_load_once_and_failed_load_has_no_fallback():
    class Provider(ModelProvider):
        loads = 0
        def _load(self):
            self.loads += 1
    provider = Provider(Settings(_env_file=None))
    provider.load()
    provider.load()
    assert provider.loads == 1 and provider.ready

    class Failed(Provider):
        def _load(self):
            self.loads += 1
            raise RuntimeError("missing model")
    failed = Failed(Settings(_env_file=None))
    for _ in range(2):
        with pytest.raises(ModelUnavailableError):
            failed.load()
    assert failed.loads == 1 and not failed.ready
    assert failed.readiness_reason == "LOAD_FAILED"


def test_text_preflight_uses_no_truncation_and_rejects_long_input():
    calls = []
    def collate(batch, **kwargs):
        calls.append(kwargs)
        return SimpleNamespace(input_ids=SimpleNamespace(shape=(1, 2049)))
    provider = TextAttributeProvider(Settings(_env_file=None))
    provider._loaded = True
    provider._schema = object()
    provider._model = SimpleNamespace(_build_schema_dicts_and_metadata=lambda schema: ([{}], None),
                                      processor=SimpleNamespace(collate_fn_inference=collate))
    with pytest.raises(InvalidInputError, match="not truncated"):
        provider.extract(["지갑"])
    assert calls == [{"max_len": None, "error_policy": "raise", "architecture": "span"}]
    assert provider.ready


def test_text_inference_failure_affects_readiness():
    provider = TextAttributeProvider(Settings(_env_file=None))
    provider._loaded = True
    provider._schema = object()
    provider._model = SimpleNamespace(_build_schema_dicts_and_metadata=lambda schema: (_ for _ in ()).throw(RuntimeError("bad")))
    with pytest.raises(ModelUnavailableError):
        provider.extract(["지갑"])
    assert provider.readiness_reason == "INFERENCE_FAILED"


@pytest.mark.parametrize("vector", [[0] * 768, [float("nan")] * 768, [True] * 768, [1] * 767])
def test_invalid_image_vectors_are_rejected(vector):
    with pytest.raises(ModelUnavailableError):
        validate_vector(vector, 768)
