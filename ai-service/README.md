# Finders AI service

Private FastAPI service for GLiNER2 physical attributes and DINOv2 image
embeddings. Inference runs locally; Spring manages database storage.

## Frozen inference contract

| Component | Configuration |
| --- | --- |
| Text model | `fastino/gliner2-multi-v1` |
| Text revision | `ce747d79a8e362d3dee0b0b26d1201f7f1a8615a` |
| Text extraction | Korean 13-label span schema, threshold `0.5`, whitespace splitter, overlapping spans allowed |
| Schema | `physical-attributes-v1` |
| Normalization | `gliner-campus-v4` |
| Input | `title-newline-content-v1` |
| Image model | `facebook/dinov2-base` |
| Image revision | `f9e44c814b77203eaa57a6bdbbd535f21ede1415` |
| Image encoding | `dinov2-exif-rgb-bit224-cls-l2-v1` |
| Image vector | 768 finite values, L2 normalized |

Models are loaded once at startup and run in evaluation and inference modes.
An unavailable model returns `503`; there is no synthetic provider fallback.

### Text attributes

`POST /v1/attributes/text`, JSON:

```json
{"texts":["검정 지갑\n검은색 가죽 지갑을 잃어버렸습니다."]}
```

The caller constructs each input from the exact `title + "\n" + content`.
Do not add categories, location metadata, or matching labels. The service keeps
the input unchanged. Results are in the same order as the request texts.

The following response illustrates the shape, not a promised model prediction:

```json
{
  "model":"fastino/gliner2-multi-v1",
  "revision":"ce747d79a8e362d3dee0b0b26d1201f7f1a8615a",
  "schema_version":"physical-attributes-v1",
  "normalization_version":"gliner-campus-v4",
  "input_version":"title-newline-content-v1",
  "results":[{
    "raw_entities":[{"label":"color","text":"검정","start":0,"end":2,"confidence":0.9}],
    "normalized_tags":[{"attribute":"color","value":"black","confidence":0.9}]
  }]
}
```

Raw entities retain model confidence and exact source text. Offsets are Unicode
code-point indices, inclusive start and exclusive end; Java UTF-16 string offsets
must be converted before slicing strings containing supplementary characters.
Invalid spans, unknown labels, or nonfinite confidence fail the inference rather
than becoming stored evidence. Successful extraction can have empty arrays.

Attribute IDs: `object`, `brand`, `model`, `color`, `material`, `marking`, `shape`,
`damage`, `part`, `count`, `connectivity`, `function`, `contents`.

Normalization applies NFKC/casefold/whitespace normalization, Mecab particle
and copula trimming, color canonicalization, and rejection of cross-line spans,
standalone directions, colors under another label, and invalid physical counts.
The particle allowlist includes `의`; both an allowed suffix and a MeCab
particle analysis are required, with a nonempty remaining stem. Quoted item
markings retain literal suffixes. Tags are deduplicated and sorted by
`(attribute, value)`. Target binding and negation are not inferred.

`app/data/konkuk_campus_v1.json` records all 36 server campus names/floor ranges,
reviewable aliases with corpus evidence indexes, and confirmed room
rules. `공C352` resolves to 공학관/C/352/3층, `신공1210` to 신공학관/1210/12층,
`종강102` to 법학관/102/1층. Engineering A rooms strip the leading building
prefix **only for floor derivation**: `공A1510` is room `1510` on floor 5,
`공A1210` floor 2, `공A1321` floor 3. Original room strings are preserved.
Recorded floors are advisory (the original map includes default values);
unknown/conflicting floors and ambiguous aliases are flagged instead of guessed.
`상허`, `기숙사`, `새관` may retain multiple candidate buildings.

The normalizer receives exact source text/spans and excludes event-place spans
from physical comparison tags. A place printed on an item (`신공1010이라고 적힌
스티커`) and product models such as `G304` remain eligible. Rules preserve source
posts, raw entities, and user-selected map locations; place tags do not enter
Jaccard. Since `gliner-campus-v4`, an event place that resolves to both a building and a room
is additionally emitted as a `place_room` tag (`{"attribute":"place_room","value":"신공학관:1010","confidence":1.0}`);
Spring treats a shared `place_room` as strong text evidence and excludes it from attribute overlap.
A building without a room is not emitted because the location score already covers it.
`detect_places()` and `normalize_tags_with_audit()` expose offline
diagnostics. Rule confidence indicates provenance strength, not probability.

Changing the dictionary or these rules requires a new normalization version in
both Python and `AiProperties`. Spring excludes old-version tags, and its Redis
namespace changes automatically. Existing rows are not automatically reprocessed.
Korean extraction quality remains subject to evaluation; deployment does not
establish a matching accuracy claim.

All items receive a preflight with GLiNER2's strict error policy and no truncation.
The API rejects an oversized batch, text, or encoded sequence with `422`. A batch
fails as a whole when any item fails; partial success is not returned.

### Image embeddings

`POST /v1/embeddings/image`, multipart form field **`file`**. The response has
`model`, `revision`, `dimension`, `encoding_version`, and `embedding`.

Only JPEG, PNG, and WEBP are accepted. MIME and decoded format must agree.
Primary JPEG frames in MPO gain-map containers are accepted as JPEG. Dimensions
are checked before pixel decoding, EXIF orientation is applied, then pixels are
converted to RGB. The pinned slow `BitImageProcessor` resizes the shortest edge
to 256, center-crops to 224×224, rescales and applies ImageNet normalization.
The DINOv2 CLS token is L2 normalized and checked for finite, nonzero 768-vector
output. Images are never persisted by this service.

### Health and errors

`GET /health/live` returns `200` when the HTTP process is running.
`GET /health/ready` returns `200` only when both providers are ready; otherwise
`503`. Its `components.textAttributes` and `components.imageEmbedding` each show
`ready`, immutable metadata and `reason` (`NOT_LOADED`, `LOAD_FAILED`,
`INFERENCE_FAILED`, or `null`). A failed modality does not block the other one.
A model-load failure requires fixing the cache/configuration and restarting.

Errors use `{"error":{"code":"...","message":"..."}}`. Request errors do
not echo submitted text. Invalid requests/images return `422`, unsupported media
`415`, oversized bodies/files `413`, and unavailable models/inference `503`.

## Runtime

The Dockerfile uses Linux Python 3.12, CPU PyTorch 2.8.0, Transformers 4.57.6,
GLiNER2 `[local]` 2.0.0, python-mecab-ko 1.3.7 and its Korean dictionary
2.1.1.post2. It pins application/model packages separately and runs `pip check`.
Do not install Transformers 5 alongside this GLiNER2 service. The Mecab wheels
contain the native runtime; the dictionary package is installed explicitly.
Only one Uvicorn worker runs to avoid loading multiple large model copies.

The container listens on port **8000**. Publish it only on a private network or
loopback; the service intentionally relies on its caller/network for access
control. The home Compose overlay uses a model-bundled GHCR image on an internal
network, without a public port or host model mounts.

| Environment | Default | Meaning |
| --- | --- | --- |
| `MODEL_DEVICE` | `cpu` | `cpu`, `cuda`, or `mps`; supplied Docker image uses CPU |
| `MODEL_CPU_THREADS` | `4` | PyTorch CPU thread count |
| `MODEL_LOCAL_FILES_ONLY` | `true` | Require existing pretrained weights |
| `MODEL_CACHE_DIR` | unset; Docker `/models/hub` | Optional Hugging Face Hub cache |
| `TEXT_MODEL_PATH` | unset | Optional exact GLiNER2 snapshot directory |
| `IMAGE_MODEL_PATH` | unset | Optional exact DINOv2 snapshot directory |
| `MAX_TEXT_BATCH_SIZE` | `16` | Texts per request |
| `MAX_TEXT_CHARACTERS` | `8000` | Code points per text |
| `MAX_ENCODER_TOKENS` | `2048` | Encoded tokens including the label schema; longer input is rejected |
| `MAX_IMAGE_BYTES` | `10485760` | Maximum uploaded image size |
| `MAX_IMAGE_PIXELS` | `40000000` | Maximum decoded pixel count |

Explicit model directories must be named with their fixed revision, typically
`.../models--OWNER--MODEL/snapshots/REVISION`. Preserve the snapshot's relative
symlinks by mounting the entire cache root, including its `blobs` directory.
Model IDs/revisions/schema versions cannot be changed through environment
variables. Mount trusted immutable snapshots read-only; directory naming is not
a cryptographic integrity check of externally modified files.

Docker additionally sets `HF_HUB_OFFLINE=1`, `TRANSFORMERS_OFFLINE=1`, and disables
telemetry. The default `bundled` target downloads only the fixed pretrained
snapshots during the build and includes them under `/models/hub`, with model
attribution. It does not download anything at startup. Model layers are independent
of application code, so a dictionary/code change can reuse the existing weights.
Do not mount another directory over `/models/hub` in this image.

```sh
docker build --platform linux/amd64 --target bundled -t finders-ai:check ./ai-service
docker run --name finders-ai-check --network none -d finders-ai:check
docker exec finders-ai-check python /service/scripts/smoke_models.py
docker rm -f finders-ai-check
```

Run these commands from the server repository root. The smoke test calls the real
HTTP API on container loopback, using synthetic text and an in-memory PNG. No
host model directory, published port, database or external network is required.
A model-free image for development with an existing read-only model cache is
built with `--build-arg APP_BASE=dependencies`; it is not the published home-server image.

The `APP_BASE` build argument selects the base of the application layers. It
defaults to the local `models` stage (libraries plus pinned weights). CI passes
the published `ghcr.io/ku-404-finders/finders-ai-models@sha256:...` base instead,
so only `app/` and the smoke script are rebuilt per push.

`publish-ai.yml` stacks the application on that base, pushes the result to
`ghcr.io/ku-404-finders/finders-ai-service` as a candidate, pulls it back for the
offline smoke test and tags only a passing digest for deployment. Pushes that do
not change the image sources reuse the previously verified digest. Pull requests
run lightweight tests without downloading pretrained models. See
[`docs/ci-ai-image.md`](../docs/ci-ai-image.md) for the build pipeline and
[`docs/ai-home-rollout.md`](../docs/ai-home-rollout.md) for publishing,
GitHub permissions and the separately approved first home-server activation.

For a native setup, install `requirements.txt` and `requirements-models.txt` in a
Python 3.12 environment, export the snapshot paths and offline settings, then run
`uvicorn app.main:app --host 127.0.0.1 --port 8000 --workers 1 --no-access-log`.

## Verification

Lightweight tests need only `requirements-dev.txt` and run with `python -m pytest`.
They inject explicit test providers and never load or download model weights.

The separate integration test requires the model dependencies and both prepared
snapshots. With `TEXT_MODEL_PATH` and `IMAGE_MODEL_PATH` set, run:

```sh
HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1 RUN_REAL_MODELS=1 \
  python -m pytest -m real_models
```

It checks actual joint readiness, Korean extraction, exact source spans,
normalization, batch/single consistency, and a real finite L2-normalized DINOv2
vector. It uses synthetic local strings and a generated image only. No datasets
are downloaded or trained on.

The campus dictionary records source hashes and alias evidence indexes.
Alias development used 80 posts; the 40×40 synthetic ranking benchmark is a
regression check, not an independent generalization test or a gold-tag evaluation.
