"""Download the application's immutable snapshots when building the AI image."""
import argparse
import hashlib
import importlib.metadata
import json
import re
import shutil
import sys
from dataclasses import dataclass
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from app.constants import IMAGE_MODEL, IMAGE_REVISION, TEXT_MODEL, TEXT_REVISION


@dataclass(frozen=True)
class ModelSpec:
    model: str
    revision: str
    required_files: tuple


MODEL_SPECS = (
    ModelSpec(TEXT_MODEL, TEXT_REVISION, (
        "README.md", "config.json", "model.safetensors", "tokenizer.json",
        "tokenizer_config.json", "special_tokens_map.json", "added_tokens.json",
        "spm.model", "encoder_config/config.json",
    )),
    ModelSpec(IMAGE_MODEL, IMAGE_REVISION, (
        "README.md", "config.json", "model.safetensors", "preprocessor_config.json",
    )),
)
LICENSE_PATTERNS = ("LICENSE*", "NOTICE*", "COPYING*")
LIBRARIES = (
    "gliner2", "torch", "transformers", "tokenizers", "huggingface-hub", "safetensors",
    "numpy", "peft", "accelerate", "sentencepiece", "python-mecab-ko", "python-mecab-ko-dic",
)


def snapshot_directory(cache_dir, spec):
    if not re.fullmatch(r"[0-9a-f]{40}", spec.revision):
        raise ValueError(f"Model revision must be an immutable commit: {spec.model}")
    if not re.fullmatch(r"[\w.-]+/[\w.-]+", spec.model):
        raise ValueError("Invalid model repository name")
    return Path(cache_dir) / ("models--" + spec.model.replace("/", "--")) / "snapshots" / spec.revision


def validate_snapshot(cache_dir, spec, downloaded_path):
    expected = snapshot_directory(cache_dir, spec)
    if Path(downloaded_path).absolute() != expected.absolute() or expected.is_symlink():
        raise ValueError(f"Downloader returned an unexpected snapshot: {spec.model}")
    repository_cache = expected.parent.parent.resolve()
    for relative in spec.required_files:
        path = expected / relative
        try:
            path.resolve(strict=True).relative_to(repository_cache)
        except (ValueError, FileNotFoundError, RuntimeError) as exc:
            raise ValueError(f"Missing or unsafe model file: {spec.model}/{relative}") from exc
        if not path.is_file() or path.stat().st_size == 0:
            raise ValueError(f"Empty or invalid model file: {spec.model}/{relative}")
    for path in expected.rglob("*"):
        if path.is_dir():
            continue
        try:
            path.resolve(strict=True).relative_to(repository_cache)
        except (ValueError, FileNotFoundError, RuntimeError) as exc:
            raise ValueError("A model file points outside its repository cache") from exc
    card = (expected / "README.md").read_text(encoding="utf-8")
    metadata = re.match(r"\A---\s*\n(.*?)\n---(?:\s|$)", card, flags=re.DOTALL)
    if not metadata or not re.search(r"^license:\s*apache-2\.0\s*$", metadata.group(1), flags=re.MULTILINE):
        raise ValueError(f"Review the license before distributing a new revision: {spec.model}")
    for relative in ("config.json",):
        with (expected / relative).open(encoding="utf-8") as source:
            if not isinstance(json.load(source), dict):
                raise ValueError(f"Invalid model configuration: {spec.model}")
    return expected


def file_metadata(path, relative):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return {"path": str(relative), "size": path.stat().st_size, "sha256": digest.hexdigest()}


def bundle_models(cache_dir, manifest_path):
    from huggingface_hub import snapshot_download

    cache_dir, manifest_path = Path(cache_dir), Path(manifest_path)
    models = []
    for spec in MODEL_SPECS:
        snapshot_directory(cache_dir, spec)
        downloaded = snapshot_download(
            repo_id=spec.model, revision=spec.revision, cache_dir=str(cache_dir),
            allow_patterns=[*spec.required_files, *LICENSE_PATTERNS],
            local_files_only=False, max_workers=2,
        )
        snapshot = validate_snapshot(cache_dir, spec, downloaded)
        models.append({
            "model": spec.model, "revision": spec.revision, "license": "apache-2.0",
            "source": f"https://huggingface.co/{spec.model}/tree/{spec.revision}",
            "snapshot": str(snapshot.relative_to(cache_dir)),
            "files": [file_metadata(path, path.relative_to(snapshot))
                      for path in sorted(snapshot.rglob("*")) if path.is_file()],
        })
    license_dir = manifest_path.parent / "licenses"
    license_dir.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(Path(__file__).parent / "licenses" / "Apache-2.0.txt", license_dir / "Apache-2.0.txt")
    manifest = {
        "format_version": 1,
        "notice": "Unmodified pretrained weights. Original model cards and repository notices are retained in each snapshot. Apache 2.0 license: licenses/Apache-2.0.txt.",
        "python": sys.version.split()[0],
        "libraries": {name: importlib.metadata.version(name) for name in LIBRARIES},
        "models": models,
    }
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"manifest": str(manifest_path), "models": [m["model"] for m in models]}))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache-dir", type=Path, default=Path("/models/hub"))
    parser.add_argument("--manifest", type=Path, default=Path("/models/model-manifest.json"))
    args = parser.parse_args()
    bundle_models(args.cache_dir, args.manifest)
