"""Exercise real inference inside the running image, including with --network none."""
import argparse
import json
import math
import struct
import sys
import time
import urllib.error
import urllib.request
import zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from app.constants import (
    IMAGE_DIMENSION, IMAGE_ENCODING_VERSION, IMAGE_MODEL, IMAGE_REVISION,
    INPUT_VERSION, LABEL_MAP, NORMALIZATION_VERSION, SCHEMA_VERSION, TEXT_MODEL, TEXT_REVISION,
)

BASE_URL = "http://127.0.0.1:8000"
SAMPLES = (
    "검정 가죽 지갑\n검은색 지갑에 작은 흠집이 있습니다.",
    "흰색 에어팟\n흰색 케이스에 파란 스티커가 붙어 있습니다.",
)


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def request_json(path, payload=None, content_type="application/json", timeout=120):
    request = urllib.request.Request(BASE_URL + path, data=payload)
    if payload is not None:
        request.add_header("Content-Type", content_type)
    with urllib.request.urlopen(request, timeout=timeout) as response:
        require(response.status == 200, f"Unexpected response: {path}")
        return json.load(response)


def await_ready(timeout):
    deadline = time.monotonic() + timeout
    last_error = "Service has not started"
    while time.monotonic() < deadline:
        try:
            ready = request_json("/health/ready", timeout=min(5, max(0.1, deadline - time.monotonic())))
            require(ready.get("status") == "ready", "Unexpected readiness response")
            return ready
        except (urllib.error.URLError, OSError) as exc:
            last_error = str(exc)
            if isinstance(exc, urllib.error.HTTPError):
                last_error = exc.read(4096).decode("utf-8", errors="replace")
            time.sleep(min(2, max(0, deadline - time.monotonic())))
    raise RuntimeError(f"Models were not ready within {timeout} seconds: {last_error}")


def validate_metadata(body, expected):
    for key, value in expected.items():
        require(body.get(key) == value, f"Unexpected {key}: expected {value}, got {body.get(key)}")


def validate_text_result(result, source):
    raw, tags = result.get("raw_entities"), result.get("normalized_tags")
    require(isinstance(raw, list) and raw, "Real model did not return any entities")
    require(isinstance(tags, list) and tags, "Real model did not return normalized tags")
    for entity in raw:
        start, end = entity.get("start"), entity.get("end")
        require(type(start) is int and type(end) is int and 0 <= start < end <= len(source), "Invalid entity offsets")
        require(source[start:end] == entity.get("text"), "Entity span does not belong to its input")
        require(entity.get("label") in LABEL_MAP.values(), "Unknown entity label")
        score = entity.get("confidence")
        require(type(score) in (int, float) and math.isfinite(score) and 0 <= score <= 1, "Invalid entity confidence")
    unique = set()
    for tag in tags:
        value = tag.get("value")
        require(tag.get("attribute") in LABEL_MAP.values() and isinstance(value, str) and value.strip(), "Invalid normalized tag")
        unique.add((tag["attribute"], value))
    require(len(unique) == len(tags), "Duplicate normalized tags")


def synthetic_png():
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xffffffff)

    width, height = 300, 150
    scanlines = b"".join(b"\x00" + bytes((35, 90, 190)) * width for _ in range(height))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(scanlines)) + chunk(b"IEND", b""))


def run(timeout=600):
    ready = await_ready(timeout)
    text_metadata = {"model": TEXT_MODEL, "revision": TEXT_REVISION, "schema_version": SCHEMA_VERSION,
                     "normalization_version": NORMALIZATION_VERSION, "input_version": INPUT_VERSION}
    image_metadata = {"model": IMAGE_MODEL, "revision": IMAGE_REVISION,
                      "encoding_version": IMAGE_ENCODING_VERSION, "dimension": IMAGE_DIMENSION}
    validate_metadata(ready["components"]["textAttributes"], text_metadata)
    validate_metadata(ready["components"]["imageEmbedding"], image_metadata)
    batch = request_json("/v1/attributes/text", json.dumps({"texts": SAMPLES}).encode("utf-8"))
    validate_metadata(batch, text_metadata)
    require(len(batch.get("results", [])) == len(SAMPLES), "Incorrect batch result count")
    for index, source in enumerate(SAMPLES):
        validate_text_result(batch["results"][index], source)
        single = request_json("/v1/attributes/text", json.dumps({"texts": [source]}).encode("utf-8"))
        validate_metadata(single, text_metadata)
        require(single["results"] == [batch["results"][index]], "Batch ordering differs from single inference")
    require(batch["results"][0] != batch["results"][1], "Distinct inputs unexpectedly produced identical entities")
    boundary = "finders-offline-model-smoke"
    multipart = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fixture.png\"\r\n"
                 "Content-Type: image/png\r\n\r\n").encode("ascii")
    multipart += synthetic_png() + f"\r\n--{boundary}--\r\n".encode("ascii")
    image = request_json("/v1/embeddings/image", multipart, f"multipart/form-data; boundary={boundary}")
    validate_metadata(image, image_metadata)
    vector = image.get("embedding")
    require(isinstance(vector, list) and len(vector) == IMAGE_DIMENSION, "Incorrect embedding dimension")
    require(all(type(value) in (int, float) and math.isfinite(value) for value in vector), "Non-finite embedding value")
    norm = math.hypot(*vector)
    require(abs(norm - 1) <= 1e-6, f"Embedding is not L2 normalized: {norm}")
    require(request_json("/health/ready")["status"] == "ready", "Inference changed readiness to unhealthy")
    print(json.dumps({"status": "passed", "text": text_metadata, "image": image_metadata,
                      "text_inputs": len(SAMPLES), "batch_order": "passed", "image_norm": norm}, ensure_ascii=False))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ready-timeout", type=int, default=600, choices=range(1, 601), metavar="1..600")
    run(parser.parse_args().ready_timeout)
