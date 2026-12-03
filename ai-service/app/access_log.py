"""Operational logs collected by the home server's Alloy/Loki pipeline.

Only request metadata (method, path, status, latency) and aggregate counts are logged.
Never log post texts, extracted spans or uploaded image bytes.
"""
import logging
import sys
import time

LOGGER_NAME = "finders_ai_service"
LOG_FORMAT = "%(asctime)s %(levelname)-5s [finders-ai] %(message)s"
SKIPPED_PATH_PREFIXES = ("/health",)  # Container healthchecks run every 15s; keep them out of the log.

LOGGER = logging.getLogger(LOGGER_NAME)


def configure_logging(level=logging.INFO):
    """Attach a single stdout handler; uvicorn's own config leaves the root logger without one."""
    LOGGER.setLevel(level)
    if not any(getattr(handler, "finders_ai_handler", False) for handler in LOGGER.handlers):
        handler = logging.StreamHandler(sys.stdout)
        handler.setFormatter(logging.Formatter(LOG_FORMAT))
        handler.finders_ai_handler = True
        LOGGER.addHandler(handler)
    return LOGGER


def elapsed_ms(started):
    return int((time.perf_counter() - started) * 1000)


class AccessLogMiddleware:
    """Pure ASGI middleware that writes one line per API request, like Spring's AccessLogFilter."""

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        path = scope.get("path", "")
        if scope["type"] != "http" or path.startswith(SKIPPED_PATH_PREFIXES):
            await self.app(scope, receive, send)
            return
        started = time.perf_counter()
        status = 500  # Reported when the app raises before sending a response.

        async def capture_status(message):
            nonlocal status
            if message["type"] == "http.response.start":
                status = message["status"]
            await send(message)

        try:
            await self.app(scope, receive, capture_status)
        finally:
            level = logging.ERROR if status >= 500 else logging.WARNING if status >= 400 else logging.INFO
            LOGGER.log(level, "HTTP %s %s %d %dms", scope.get("method", "-"), path, status, elapsed_ms(started))
