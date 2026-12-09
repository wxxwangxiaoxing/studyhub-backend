import json
import logging
import os
import re

os.environ["STUDYHUB_AI_INTERNAL_TOKEN"] = "test-internal-token-please-rotate-123456"

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app import main
from app.observability import (
    JsonFormatter,
    RequestIdFilter,
    RequestIdMiddleware,
    get_request_id,
    request_id_ctx,
)


def test_request_id_is_returned_and_reused() -> None:
    with TestClient(main.app) as client:
        response = client.get("/health", headers={"X-Request-Id": "req-python-1"})

    assert response.status_code == 200
    assert response.headers["X-Request-Id"] == "req-python-1"


def test_invalid_request_id_is_replaced_with_uuid() -> None:
    with TestClient(main.app) as client:
        response = client.get("/health", headers={"X-Request-Id": "invalid request id"})

    request_id = response.headers["X-Request-Id"]
    assert re.fullmatch(r"[0-9a-f-]{36}", request_id)
    assert request_id != "invalid request id"


def test_error_response_also_contains_request_id() -> None:
    with TestClient(main.app) as client:
        response = client.get(
            "/internal/ai/rag/stats",
            headers={"X-Request-Id": "req-error-1"},
        )

    assert response.status_code == 401
    assert response.headers["X-Request-Id"] == "req-error-1"


def test_unhandled_error_response_also_contains_request_id() -> None:
    probe = FastAPI()
    probe.add_middleware(RequestIdMiddleware)

    @probe.get("/boom")
    def boom() -> None:
        raise RuntimeError("boom")

    with TestClient(probe, raise_server_exceptions=False) as client:
        response = client.get("/boom", headers={"X-Request-Id": "req-error-500"})

    assert response.status_code == 500
    assert response.headers["X-Request-Id"] == "req-error-500"


def test_context_var_and_logging_filter_share_request_id() -> None:
    probe = FastAPI()
    probe.add_middleware(RequestIdMiddleware)

    @probe.get("/probe")
    def probe_endpoint() -> dict[str, str | None]:
        return {"requestId": get_request_id()}

    with TestClient(probe) as client:
        response = client.get("/probe", headers={"X-Request-Id": "req-context-1"})
    assert response.json() == {"requestId": "req-context-1"}

    token = request_id_ctx.set("req-log-1")
    try:
        record = logging.LogRecord("test", logging.INFO, __file__, 1, "password=secret-value", (), None)
        assert RequestIdFilter().filter(record)
        payload = json.loads(JsonFormatter().format(record))
    finally:
        request_id_ctx.reset(token)

    assert payload["requestId"] == "req-log-1"
    assert payload["message"] == "password=***"
    assert "secret-value" not in payload["message"]
    assert {"timestamp", "level", "logger", "thread", "requestId", "message"} <= payload.keys()
