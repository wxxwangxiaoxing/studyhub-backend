import json
import logging
import logging.config
import re
import uuid
from contextvars import ContextVar
from datetime import datetime, timezone
from typing import Any, Awaitable, Callable

_REQUEST_ID_PATTERN = re.compile(r"^[A-Za-z0-9._-]{1,64}$")
_SENSITIVE_TEXT_PATTERN = re.compile(
    r"(?i)(password|passwd|token|authorization|api[_-]?key|secret)(\s*[:=]\s*)([^\s,;]+)"
)
_BEARER_TOKEN_PATTERN = re.compile(r"(?i)(Bearer\s+)([A-Za-z0-9._~+/=-]+)")
_MAX_LOG_MESSAGE_LENGTH = 4000

request_id_ctx: ContextVar[str | None] = ContextVar("request_id", default=None)


def get_request_id() -> str | None:
    return request_id_ctx.get()


def normalize_or_generate(value: str | None) -> str:
    if value and _REQUEST_ID_PATTERN.fullmatch(value):
        return value
    return str(uuid.uuid4())


def _redact(value: str) -> str:
    redacted = _BEARER_TOKEN_PATTERN.sub(r"\1***", value)
    redacted = _SENSITIVE_TEXT_PATTERN.sub(r"\1\2***", redacted)
    if len(redacted) > _MAX_LOG_MESSAGE_LENGTH:
        return redacted[:_MAX_LOG_MESSAGE_LENGTH] + "...[truncated]"
    return redacted


class RequestIdFilter(logging.Filter):
    def filter(self, record: logging.LogRecord) -> bool:
        record.requestId = get_request_id() or "-"
        return True


class JsonFormatter(logging.Formatter):
    def format(self, record: logging.LogRecord) -> str:
        payload: dict[str, Any] = {
            "timestamp": datetime.fromtimestamp(record.created, timezone.utc).isoformat(),
            "level": record.levelname,
            "logger": record.name,
            "thread": record.threadName,
            "requestId": getattr(record, "requestId", None) or get_request_id() or "-",
            "message": _redact(record.getMessage()),
        }
        if record.exc_info:
            payload["exception"] = _redact(self.formatException(record.exc_info))
        return json.dumps(payload, ensure_ascii=False, default=str)


class RequestIdMiddleware:
    """ASGI middleware：建立 ContextVar、注入日志过滤器并回写响应头。"""

    def __init__(self, app: Callable[..., Awaitable[None]]) -> None:
        self.app = app

    async def __call__(self, scope: dict, receive: Callable, send: Callable) -> None:
        if scope.get("type") != "http":
            await self.app(scope, receive, send)
            return

        headers = dict(scope.get("headers", []))
        raw_request_id = headers.get(b"x-request-id", b"").decode("latin-1")
        request_id = normalize_or_generate(raw_request_id)
        token = request_id_ctx.set(request_id)
        state = scope.setdefault("state", {})
        if isinstance(state, dict):
            state["request_id"] = request_id

        response_started = False

        async def send_with_request_id(message: dict) -> None:
            nonlocal response_started
            if message.get("type") == "http.response.start":
                response_started = True
                response_headers = [
                    (key, value)
                    for key, value in message.get("headers", [])
                    if key.lower() != b"x-request-id"
                ]
                response_headers.append((b"x-request-id", request_id.encode("ascii")))
                message["headers"] = response_headers
            await send(message)

        try:
            await self.app(scope, receive, send_with_request_id)
        except Exception:
            if not response_started:
                body = json.dumps({"detail": "内部服务器错误"}, ensure_ascii=False).encode("utf-8")
                await send_with_request_id(
                    {
                        "type": "http.response.start",
                        "status": 500,
                        "headers": [
                            (b"content-type", b"application/json"),
                            (b"content-length", str(len(body)).encode("ascii")),
                        ],
                    }
                )
                await send({"type": "http.response.body", "body": body})
            raise
        finally:
            request_id_ctx.reset(token)


def configure_logging() -> None:
    logging.config.dictConfig(
        {
            "version": 1,
            "disable_existing_loggers": False,
            "formatters": {"json": {"()": JsonFormatter}},
            "filters": {"request_id": {"()": RequestIdFilter}},
            "handlers": {
                "console": {
                    "class": "logging.StreamHandler",
                    "formatter": "json",
                    "filters": ["request_id"],
                    "stream": "ext://sys.stdout",
                }
            },
            "root": {"level": "INFO", "handlers": ["console"]},
        }
    )
