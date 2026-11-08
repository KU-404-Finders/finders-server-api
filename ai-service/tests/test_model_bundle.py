import json
import sys
from types import SimpleNamespace

import pytest

from scripts import bundle_models


def cached_snapshot(cache, spec):
    snapshot = bundle_models.snapshot_directory(cache, spec)
    blobs = snapshot.parent.parent / "blobs"
    blobs.mkdir(parents=True)
    for index, relative in enumerate(spec.required_files):
        path = snapshot / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        blob = blobs / f"file-{index}"
        if relative == "README.md":
            content = b"---\nlicense: apache-2.0\n---\nOriginal model card\n"
        elif relative.endswith(".json"):
            content = b'{"fixture":true}'
        else:
            content = b"fixture-weight-or-tokenizer"
        blob.write_bytes(content)
        path.symlink_to(blob)
    return snapshot


def test_accepts_self_contained_hub_snapshot_links(tmp_path):
    spec = bundle_models.MODEL_SPECS[0]
    snapshot = cached_snapshot(tmp_path, spec)
    assert bundle_models.validate_snapshot(tmp_path, spec, snapshot) == snapshot


@pytest.mark.parametrize("revision", ["main", "v1", "a" * 39, "../escape"])
def test_requires_full_immutable_revision(tmp_path, revision):
    spec = bundle_models.ModelSpec("owner/model", revision, ())
    with pytest.raises(ValueError, match="immutable commit"):
        bundle_models.snapshot_directory(tmp_path, spec)


def test_rejects_a_different_downloaded_revision(tmp_path):
    spec = bundle_models.MODEL_SPECS[0]
    snapshot = cached_snapshot(tmp_path, spec)
    with pytest.raises(ValueError, match="unexpected snapshot"):
        bundle_models.validate_snapshot(tmp_path, spec, snapshot.parent / ("b" * 40))


@pytest.mark.parametrize("broken", ["missing", "empty", "outside-cache"])
def test_rejects_incomplete_or_external_weights(tmp_path, broken):
    spec = bundle_models.MODEL_SPECS[1]
    snapshot = cached_snapshot(tmp_path / "hub", spec)
    weights = snapshot / "model.safetensors"
    weights.unlink()
    if broken == "empty":
        weights.touch()
    elif broken == "outside-cache":
        external = tmp_path / "external"
        external.write_bytes(b"outside cache")
        weights.symlink_to(external)
    with pytest.raises(ValueError, match="model file"):
        bundle_models.validate_snapshot(tmp_path / "hub", spec, snapshot)


def test_license_change_requires_review(tmp_path):
    spec = bundle_models.MODEL_SPECS[0]
    snapshot = cached_snapshot(tmp_path, spec)
    (snapshot / "README.md").write_text("---\nlicense: custom\n---\n", encoding="utf-8")
    with pytest.raises(ValueError, match="Review the license"):
        bundle_models.validate_snapshot(tmp_path, spec, snapshot)


def test_downloads_only_pinned_inference_files_and_records_checksums(tmp_path, monkeypatch):
    calls = []

    def download(**kwargs):
        calls.append(kwargs)
        spec = next(spec for spec in bundle_models.MODEL_SPECS if spec.model == kwargs["repo_id"])
        return str(cached_snapshot(tmp_path / "hub", spec))

    monkeypatch.setitem(sys.modules, "huggingface_hub", SimpleNamespace(snapshot_download=download))
    monkeypatch.setattr(bundle_models.importlib.metadata, "version", lambda _: "test-version")
    manifest_path = tmp_path / "model-manifest.json"
    bundle_models.bundle_models(tmp_path / "hub", manifest_path)
    manifest = json.loads(manifest_path.read_text())
    assert (tmp_path / "licenses" / "Apache-2.0.txt").is_file()
    for spec, call, recorded in zip(bundle_models.MODEL_SPECS, calls, manifest["models"]):
        assert call["revision"] == spec.revision == recorded["revision"]
        assert call["allow_patterns"] == [*spec.required_files, *bundle_models.LICENSE_PATTERNS]
        assert "pytorch_model.bin" not in call["allow_patterns"]
        assert recorded["license"] == "apache-2.0"
        assert {file["path"] for file in recorded["files"]} == set(spec.required_files)
        assert all(len(file["sha256"]) == 64 and file["size"] > 0 for file in recorded["files"])


def test_failed_download_does_not_write_success_manifest(tmp_path, monkeypatch):
    def download(**_):
        raise ConnectionError("Hub download failed")

    monkeypatch.setitem(sys.modules, "huggingface_hub", SimpleNamespace(snapshot_download=download))
    manifest_path = tmp_path / "model-manifest.json"
    with pytest.raises(ConnectionError):
        bundle_models.bundle_models(tmp_path / "hub", manifest_path)
    assert not manifest_path.exists()
