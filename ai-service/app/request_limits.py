"""Bound embedding bodies before Starlette's multipart parser can spool them."""
from fastapi.responses import JSONResponse


class RequestBodyLimitMiddleware:
    def __init__(self, app, image_limit: int, text_limit: int) -> None:
        self.app = app
        self.limits = {
            "/v1/embeddings/image": image_limit + 64 * 1024,
            "/v1/attributes/text": text_limit + 64 * 1024,
        }

    async def __call__(self, scope, receive, send):
        limit = self.limits.get(scope.get("path"))
        if scope["type"] != "http" or scope.get("method") != "POST" or limit is None:
            await self.app(scope, receive, send)
            return
        body = bytearray()
        headers = dict(scope.get("headers", []))
        try:
            declared_size = int(headers.get(b"content-length", b"0"))
        except ValueError:
            declared_size = 0  # The actual streamed size is always enforced.
        oversized = declared_size > limit
        while not oversized:
            message = await receive()
            if message["type"] == "http.disconnect":
                return
            chunk = message.get("body", b"")
            oversized = len(body) + len(chunk) > limit
            if not oversized:
                body.extend(chunk)
            if not message.get("more_body", False):
                break
        if oversized:
            response = JSONResponse(
                status_code=413,
                content={"error": {"code": "REQUEST_TOO_LARGE", "message": "Request exceeds the configured body limit."}},
            )
            await response(scope, receive, send)
            return
        delivered = False

        async def bounded_receive():
            nonlocal delivered
            if delivered:
                return await receive()
            delivered = True
            return {"type": "http.request", "body": bytes(body), "more_body": False}

        await self.app(scope, bounded_receive, send)
