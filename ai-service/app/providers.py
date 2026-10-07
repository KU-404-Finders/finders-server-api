"""Real, pinned, process-local model providers. No synthetic production mode."""
import math
import os
import threading
from pathlib import Path

from app.constants import (
    IMAGE_DIMENSION, IMAGE_ENCODING_VERSION, IMAGE_MODEL, IMAGE_REVISION,
    INPUT_VERSION, LABEL_MAP, NORMALIZATION_VERSION, SCHEMA_VERSION,
    TEXT_MODEL, TEXT_REVISION, TEXT_THRESHOLD,
)
from app.errors import InvalidInputError, ModelUnavailableError
from app.normalization import normalize_tags
from app.vectors import validate_vector

# Model libraries must see these before import. No post text or image telemetry.
os.environ.setdefault("HF_HUB_DISABLE_TELEMETRY", "1")
os.environ.setdefault("DO_NOT_TRACK", "1")
os.environ.setdefault("TOKENIZERS_PARALLELISM", "false")


def snapshot_path(model, revision, explicit_path, settings):
    if explicit_path:
        path = Path(explicit_path)
        if not path.is_dir() or path.name != revision:
            raise ValueError("Model path must be the configured immutable snapshot directory")
        return str(path)
    from huggingface_hub import snapshot_download
    return snapshot_download(
        repo_id=model, revision=revision, cache_dir=settings.model_cache_dir,
        local_files_only=settings.model_local_files_only,
        allow_patterns=["*.json", "*.safetensors", "*.model", "encoder_config/*"],
    )


def validate_entities(raw, source):
    if not isinstance(raw, dict) or not isinstance(raw.get("entities"), dict):
        raise ValueError("GLiNER2 returned an invalid entity envelope")
    result = []
    for label, values in raw["entities"].items():
        if label not in LABEL_MAP or not isinstance(values, list):
            raise ValueError("GLiNER2 returned an unknown label or invalid entities")
        for item in values:
            if not isinstance(item, dict):
                raise ValueError("GLiNER2 returned an invalid entity")
            start, end, text, confidence = (item.get(k) for k in ("start", "end", "text", "confidence"))
            if not (type(start) is int and type(end) is int and isinstance(text, str)
                    and 0 <= start < end <= len(source) and source[start:end] == text):
                raise ValueError("GLiNER2 returned an invalid source span")
            if (isinstance(confidence, bool) or not isinstance(confidence, (int, float))
                    or not math.isfinite(confidence) or not 0 <= confidence <= 1):
                raise ValueError("GLiNER2 returned invalid confidence")
            result.append({"label": LABEL_MAP[label], "text": text, "start": start,
                           "end": end, "confidence": float(confidence)})
    return result


class ModelProvider:
    def __init__(self, settings):
        self.settings = settings
        self._loaded = False
        self._load_error = False
        self._inference_error = False
        self._lock = threading.Lock()

    @property
    def ready(self):
        return self._loaded and not self._inference_error

    @property
    def readiness_reason(self):
        if self.ready:
            return None
        if self._inference_error:
            return "INFERENCE_FAILED"
        return "LOAD_FAILED" if self._load_error else "NOT_LOADED"

    def load(self):
        with self._lock:
            if self._loaded:
                return
            if self._load_error:
                raise ModelUnavailableError("Model loading failed; correct the cache/configuration and restart.")
            try:
                self._load()
                self._loaded = True
            except Exception as exc:
                self._load_error = True
                raise ModelUnavailableError("Model could not be loaded from its pinned snapshot.") from exc


class TextAttributeProvider(ModelProvider):
    model = TEXT_MODEL
    revision = TEXT_REVISION
    schema_version = SCHEMA_VERSION
    normalization_version = NORMALIZATION_VERSION
    input_version = INPUT_VERSION

    def _load(self):
        import torch
        from gliner2 import GLiNER2
        from mecab import MeCab

        torch.set_num_threads(self.settings.model_cpu_threads)
        path = snapshot_path(self.model, self.revision, self.settings.text_model_path, self.settings)
        # Resolve the immutable snapshot first: GLiNER2's auto-loader does not
        # propagate all Hub keyword arguments to its nested tokenizer loader.
        model = GLiNER2.from_pretrained(path, map_location=self.settings.model_device,
                                       local_files_only=True, word_splitter="whitespace")
        model.eval()
        mecab = MeCab()
        schema = model.create_schema().entities(list(LABEL_MAP))
        self._torch, self._model, self._mecab, self._schema = torch, model, mecab, schema

    def extract(self, texts):
        self.load()
        with self._lock:
            try:
                schema_dicts, _ = self._model._build_schema_dicts_and_metadata([self._schema])
                # Validate every item first. The library's inference default can
                # otherwise replace malformed examples with fallback records.
                for text in texts:
                    try:
                        batch = self._model.processor.collate_fn_inference(
                            [(text, schema_dicts[0])], max_len=None,
                            error_policy="raise", architecture="span",
                        )
                    except ValueError as exc:
                        raise InvalidInputError("TEXT_NOT_ENCODABLE", "A text cannot be encoded without truncation.") from exc
                    if int(batch.input_ids.shape[-1]) > self.settings.max_encoder_tokens:
                        raise InvalidInputError("TEXT_TOKEN_LIMIT_EXCEEDED", "A text exceeds the encoder token limit; input was not truncated.")
                results = []
                with self._torch.inference_mode():
                    for text in texts:
                        raw = self._model.extract(
                            text, self._schema, threshold=TEXT_THRESHOLD,
                            include_spans=True, include_confidence=True,
                            max_len=None, overlap_policy="allow",
                        )
                        entities = validate_entities(raw, text)
                        results.append({"raw_entities": entities,
                                        "normalized_tags": normalize_tags(entities, self._mecab, source_text=text)})
                self._inference_error = False
                return results
            except InvalidInputError:
                raise
            except Exception as exc:
                self._inference_error = True
                raise ModelUnavailableError("Text attribute inference failed.") from exc


class ImageEmbeddingProvider(ModelProvider):
    model = IMAGE_MODEL
    revision = IMAGE_REVISION
    encoding_version = IMAGE_ENCODING_VERSION
    dimension = IMAGE_DIMENSION

    def _load(self):
        import torch
        from transformers import AutoImageProcessor, AutoModel

        torch.set_num_threads(self.settings.model_cpu_threads)
        path = snapshot_path(self.model, self.revision, self.settings.image_model_path, self.settings)
        processor = AutoImageProcessor.from_pretrained(path, local_files_only=True,
                                                        use_fast=False, trust_remote_code=False)
        model = AutoModel.from_pretrained(path, local_files_only=True, use_safetensors=True,
                                         trust_remote_code=False)
        if model.config.model_type != "dinov2" or model.config.hidden_size != self.dimension:
            raise ValueError("Image encoder must be DINOv2-base with 768 dimensions")
        model.to(self.settings.model_device)
        model.eval()
        self._torch, self._model, self._processor = torch, model, processor

    def embed(self, image):
        self.load()
        with self._lock:
            try:
                encoded = self._processor(images=[image], return_tensors="pt")
                encoded = {key: value.to(self.settings.model_device) for key, value in encoded.items()}
                with self._torch.inference_mode():
                    cls = self._model(**encoded).last_hidden_state[:, 0, :]
                    normalized = self._torch.nn.functional.normalize(cls, p=2, dim=-1)
                vector = validate_vector(normalized[0].detach().cpu().tolist(), self.dimension)
                self._inference_error = False
                return vector
            except Exception as exc:
                self._inference_error = True
                raise ModelUnavailableError("Image embedding inference failed.") from exc
