"""Offline HTTP verification against a running loopback-only AI service."""
import argparse
import hashlib
import io
import json
import math
import os
import platform
from datetime import datetime, timezone
from importlib.metadata import version
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, build_opener, ProxyHandler

import numpy as np
from PIL import Image


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--reference", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    base_url = "http://127.0.0.1:8000"
    opener = build_opener(ProxyHandler({}))

    def request(path, body=None, mime=None):
        headers = {"Content-Type": mime} if mime else {}
        try:
            with opener.open(Request(base_url + path, data=body, headers=headers), timeout=180) as response:
                return response.status, json.loads(response.read())
        except HTTPError as exc:
            return exc.code, json.loads(exc.read())

    def text(texts):
        return request("/v1/attributes/text", json.dumps({"texts": texts}, ensure_ascii=False).encode(), "application/json")

    def image(data, mime, field="file"):
        boundary = "finders-local-ai-reference-7b24"
        body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"{field}\"; filename=\"image\"\r\n"
                f"Content-Type: {mime}\r\n\r\n").encode() + data + f"\r\n--{boundary}--\r\n".encode()
        return request("/v1/embeddings/image", body, f"multipart/form-data; boundary={boundary}")

    status, readiness = request("/health/ready")
    assert status == 200, readiness
    assert request("/health/live")[0] == 200
    inputs = ["검정 가죽 지갑\n검은색 지갑에 작은 흠집이 있습니다.",
              "흰색 에어팟\n흰색 케이스에 파란 스티커가 붙어 있습니다."]
    status, batch = text(inputs)
    assert status == 200, batch
    assert len(batch["results"]) == len(inputs)
    for source, row in zip(inputs, batch["results"]):
        status, single = text([source])
        assert status == 200 and single["results"][0] == row
        assert row["raw_entities"] and row["normalized_tags"]
        for entity in row["raw_entities"]:
            assert source[entity["start"]:entity["end"]] == entity["text"]
            assert math.isfinite(entity["confidence"]) and 0 <= entity["confidence"] <= 1
        tags = [(tag["attribute"], tag["value"]) for tag in row["normalized_tags"]]
        assert tags == sorted(set(tags))
    empty_candidates = ["안녕하세요.\n감사합니다.", "문의드립니다.\n확인 부탁드립니다.", "분실했어요\n찾아주세요"]
    status, empty_batch = text(empty_candidates)
    assert status == 200, empty_batch
    empty_examples = [{"text": source, **row} for source, row in zip(empty_candidates, empty_batch["results"])
                      if not row["normalized_tags"]]
    assert empty_examples, empty_batch
    print(json.dumps({"text_batch_passed": True, "empty_examples": empty_examples}, ensure_ascii=False), flush=True)

    expected_errors = []
    def check_error(name, response, expected_status, expected_code):
        status, body = response
        assert status == expected_status and body["error"]["code"] == expected_code, (name, status, body)
        expected_errors.append({"case": name, "status": status, "code": body["error"]["code"]})

    check_error("blank_text", text([" "]), 422, "INVALID_REQUEST")
    check_error("empty_batch", text([]), 422, "INVALID_REQUEST")
    check_error("malformed_json", request("/v1/attributes/text", b"{not-json", "application/json"), 422, "INVALID_REQUEST")
    check_error("invalid_image_bytes", image(b"not-image-bytes", "image/jpeg"), 422, "INVALID_IMAGE")
    check_error("unsupported_mime", image(b"not-image-bytes", "text/plain"), 415, "UNSUPPORTED_MEDIA_TYPE")
    png = io.BytesIO()
    Image.new("RGB", (8, 8), "blue").save(png, format="PNG")
    check_error("image_mime_mismatch", image(png.getvalue(), "image/jpeg"), 422, "IMAGE_MIME_MISMATCH")
    check_error("wrong_multipart_field", image(png.getvalue(), "image/png", "image"), 422, "INVALID_REQUEST")

    reference = json.loads((args.reference / "results_dinov2/results.json").read_text())
    expected = np.load(args.reference / "results_dinov2/embeddings.npy", allow_pickle=False)
    assert reference["fine_tuned"] is False and expected.shape == (7, 768)
    config = json.loads((Path(os.environ["IMAGE_MODEL_PATH"]) / "preprocessor_config.json").read_text())
    assert all(config[key] == value for key, value in reference["preprocessing"].items())
    actual, source_images, image_metadata = [], [], None
    for row in reference["images"]:
        path = args.reference / row["name"]
        assert path.parent == args.reference
        data = path.read_bytes()
        digest = hashlib.sha256(data).hexdigest()
        assert digest == row["sha256"], row["name"]
        with Image.open(io.BytesIO(data)) as opened:
            mime = {"JPEG": "image/jpeg", "MPO": "image/jpeg", "PNG": "image/png", "WEBP": "image/webp"}[opened.format]
        status, body = image(data, mime)
        assert status == 200, body
        assert body["model"] == reference["model"] and body["revision"] == reference["revision"]
        assert body["dimension"] == len(body["embedding"]) == 768
        assert body["encoding_version"] == "dinov2-exif-rgb-bit224-cls-l2-v1"
        vector = np.asarray(body["embedding"], dtype=np.float64)
        assert np.isfinite(vector).all() and abs(float(np.linalg.norm(vector)) - 1) <= 1e-6
        actual.append(vector)
        image_metadata = {key: value for key, value in body.items() if key != "embedding"}
        source_images.append({"name": row["name"], "sha256": digest})
        print("Verified reference image", len(actual), flush=True)
    actual = np.asarray(actual)
    max_vector_error = float(np.abs(actual - expected).max())
    max_cosine_error = float(np.abs(actual @ actual.T - expected @ expected.T).max())
    assert max_vector_error <= 5e-5, max_vector_error
    assert max_cosine_error <= 1e-5, max_cosine_error
    assert request("/health/ready")[0] == 200

    report = {
        "passed": True, "created_at": datetime.now(timezone.utc).isoformat(),
        "api": base_url, "network": "isolated container loopback; inference offline",
        "readiness": readiness,
        "runtime": {"python": platform.python_version(), **{package: version(package) for package in
                    ("gliner2", "torch", "transformers", "Pillow", "numpy", "python-mecab-ko", "python-mecab-ko-dic")}},
        "text": {"batch_order_and_single_consistency": True, "span_validation": True,
                 "tag_sort_and_deduplication": True, "input_count": len(inputs),
                 "metadata": {key: value for key, value in batch.items() if key != "results"},
                 "synthetic_results": [{"text": source, **row} for source, row in zip(inputs, batch["results"])],
                 "empty_tag_examples": empty_examples},
        "image": {"count": 7, "response": image_metadata, "source_hashes_matched": True,
                  "source_images": source_images, "preprocessing_matches_reference": True,
                  "preprocessing": reference["preprocessing"], "finite_and_l2_normalized": True,
                  "max_absolute_vector_error": max_vector_error, "vector_atol": 5e-5,
                  "max_absolute_cosine_error": max_cosine_error, "cosine_atol": 1e-5,
                  "reference_runtime": {key: reference[key] for key in ("python", "torch", "transformers")},
                  "fine_tuned": False},
        "invalid_request_cases": expected_errors,
        "interpretation": "Checks local inference and reference reproducibility; does not establish matching accuracy.",
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({"passed": True, "max_absolute_vector_error": max_vector_error,
                      "max_absolute_cosine_error": max_cosine_error}), flush=True)


if __name__ == "__main__":
    main()
