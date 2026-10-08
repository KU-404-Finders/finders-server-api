FROM python:3.12-slim-bookworm AS dependencies

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    HF_HUB_OFFLINE=1 \
    TRANSFORMERS_OFFLINE=1 \
    HF_HUB_DISABLE_TELEMETRY=1 \
    DO_NOT_TRACK=1 \
    TOKENIZERS_PARALLELISM=false \
    MODEL_DEVICE=cpu \
    MODEL_CPU_THREADS=2 \
    MODEL_LOCAL_FILES_ONLY=true \
    MODEL_CACHE_DIR=/models/hub

WORKDIR /service
RUN apt-get update && apt-get install -y --no-install-recommends libgomp1 \
    && rm -rf /var/lib/apt/lists/*
COPY requirements.txt requirements-models.txt ./
# CPU wheels avoid downloading the CUDA runtime. Mecab's pinned wheels include
# its native library and the separate Korean dictionary package.
RUN pip install torch==2.8.0 --index-url https://download.pytorch.org/whl/cpu \
    && pip install -r requirements.txt -r requirements-models.txt \
    && pip check
RUN useradd --create-home --uid 10001 service && mkdir -p /models/hub && chown -R service:service /models

FROM dependencies AS model-download
COPY app/constants.py ./app/constants.py
COPY scripts/bundle_models.py ./scripts/bundle_models.py
COPY scripts/licenses ./scripts/licenses
RUN HF_HUB_OFFLINE=0 TRANSFORMERS_OFFLINE=0 python scripts/bundle_models.py \
    --cache-dir /models/hub --manifest /models/model-manifest.json

FROM dependencies AS runtime
COPY --chown=service:service app ./app
COPY --chown=service:service scripts/smoke_models.py ./scripts/smoke_models.py
USER service
EXPOSE 8000
HEALTHCHECK --interval=30s --timeout=5s --start-period=180s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health/ready', timeout=4)" || exit 1
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1", "--no-access-log"]

FROM runtime AS bundled
COPY --from=model-download --chown=service:service /models /models
