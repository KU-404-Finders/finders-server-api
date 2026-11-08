import asyncio
import logging
from contextlib import asynccontextmanager
from typing import Optional

from fastapi import FastAPI, File, Request, UploadFile
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.concurrency import run_in_threadpool

from app.constants import IMAGE_DIMENSION
from app.errors import InvalidInputError, PayloadTooLargeError, ServiceError, UnsupportedMediaError
from app.images import ALLOWED_IMAGE_TYPES, decode_and_normalize_image
from app.providers import ImageEmbeddingProvider, TextAttributeProvider
from app.request_limits import RequestBodyLimitMiddleware
from app.schemas import ImageEmbeddingResponse, TextAttributeRequest, TextAttributeResponse
from app.settings import Settings

LOGGER = logging.getLogger("finders_ai_service")


def create_app(settings: Optional[Settings] = None, text_provider=None, image_provider=None):
    config = settings or Settings()
    text = text_provider if text_provider is not None else TextAttributeProvider(config)
    image = image_provider if image_provider is not None else ImageEmbeddingProvider(config)

    @asynccontextmanager
    async def lifespan(application):
        # Serialize inference to prevent CPU oversubscription.
        application.state.inference_slot = asyncio.Semaphore(1)
        for name, provider in (("textAttributes", text), ("imageEmbedding", image)):
            try:
                await run_in_threadpool(provider.load)
            except ServiceError as exc:
                # Never log post contents, spans or uploaded image bytes.
                LOGGER.error("%s startup failed: %s", name, type(exc.__cause__).__name__)
        yield

    application = FastAPI(title="Finders attribute and image service", version="2.0.0", lifespan=lifespan)
    application.state.text_provider = text
    application.state.image_provider = image
    application.add_middleware(
        RequestBodyLimitMiddleware, image_limit=config.max_image_bytes,
        text_limit=config.max_text_batch_size * config.max_text_characters * 6,
    )

    @application.exception_handler(ServiceError)
    async def service_error(request: Request, exc: ServiceError):
        return JSONResponse(status_code=exc.status_code,
                            content={"error": {"code": exc.code, "message": exc.message}})

    @application.exception_handler(RequestValidationError)
    async def validation_error(request: Request, exc: RequestValidationError):
        return JSONResponse(status_code=422,
                            content={"error": {"code": "INVALID_REQUEST", "message": "Request validation failed."}})

    @application.get("/health/live")
    async def live():
        return {"status": "ok", "service": "finders-ai-service"}

    @application.get("/health/ready")
    async def ready():
        components = {
            "textAttributes": {"ready": text.ready, "reason": text.readiness_reason,
                               "model": text.model, "revision": text.revision,
                               "schema_version": text.schema_version,
                               "normalization_version": text.normalization_version,
                               "input_version": text.input_version},
            "imageEmbedding": {"ready": image.ready, "reason": image.readiness_reason,
                               "model": image.model, "revision": image.revision,
                               "encoding_version": image.encoding_version,
                               "dimension": IMAGE_DIMENSION},
        }
        is_ready = text.ready and image.ready
        return JSONResponse(status_code=200 if is_ready else 503,
                            content={"status": "ready" if is_ready else "not_ready", "components": components})

    @application.post("/v1/attributes/text", response_model=TextAttributeResponse)
    async def attributes(request: TextAttributeRequest):
        if len(request.texts) > config.max_text_batch_size:
            raise InvalidInputError("TEXT_BATCH_TOO_LARGE", "Text batch exceeds the configured item limit.")
        if any(len(value) > config.max_text_characters for value in request.texts):
            raise InvalidInputError("TEXT_TOO_LONG", "A text exceeds the configured character limit.")
        async with application.state.inference_slot:
            results = await run_in_threadpool(text.extract, request.texts)
        return TextAttributeResponse(
            model=text.model, revision=text.revision, schema_version=text.schema_version,
            normalization_version=text.normalization_version, input_version=text.input_version,
            results=results,
        )

    @application.post("/v1/embeddings/image", response_model=ImageEmbeddingResponse)
    async def embedding(file: UploadFile = File(...)):
        content_type = (file.content_type or "").split(";", 1)[0].strip().lower()
        try:
            if content_type not in ALLOWED_IMAGE_TYPES:
                raise UnsupportedMediaError("Only JPEG, PNG, and WEBP images are supported.")
            buffer = bytearray()
            while True:
                chunk = await file.read(64 * 1024)
                if not chunk:
                    break
                if len(buffer) + len(chunk) > config.max_image_bytes:
                    raise PayloadTooLargeError("Image exceeds the configured byte limit.")
                buffer.extend(chunk)
        finally:
            await file.close()
        async with application.state.inference_slot:
            normalized, _ = await run_in_threadpool(decode_and_normalize_image, bytes(buffer), content_type,
                                                    config.max_image_pixels)
            try:
                vector = await run_in_threadpool(image.embed, normalized)
            finally:
                normalized.close()
        return ImageEmbeddingResponse(model=image.model, revision=image.revision,
                                      dimension=IMAGE_DIMENSION, encoding_version=image.encoding_version,
                                      embedding=vector)

    return application


app = create_app()
