import asyncio
import base64
from contextlib import closing
import os
import sqlite3
import threading

TEST_INTERNAL_TOKEN = "test-internal-token-please-rotate-123456"
os.environ["STUDYHUB_AI_INTERNAL_TOKEN"] = TEST_INTERNAL_TOKEN

import pytest
from fastapi.testclient import TestClient
from pydantic import ValidationError
from qdrant_client import QdrantClient

from app import main
from app.config import Settings, settings
from app.services import doc_parser, llm_client
from app.services.rag_store import PersistentHybridRagStore

INTERNAL_HEADERS = {"X-Internal-Token": TEST_INTERNAL_TOKEN}
DOC_CATEGORIES = ["后端架构", "数据库", "前端工程", "AI 工程", "工程规范", "未分类"]
DEFAULT_CATEGORY = "未分类"


class TestEmbeddings:
    def passage_embed(self, documents):
        return ([1.0] + [0.0] * 511 for _ in documents)

    def query_embed(self, query):
        return self.passage_embed([query])


@pytest.fixture
def client(tmp_path, monkeypatch):
    qdrant = QdrantClient(":memory:")
    store = PersistentHybridRagStore(str(tmp_path / "revisions.db"), client=qdrant, embedder=TestEmbeddings())
    monkeypatch.setattr(main, "rag_store", store)
    monkeypatch.setattr(settings, "openai_api_key", "")
    monkeypatch.setattr(settings, "fallback_api_key", "")
    with TestClient(main.app) as api:
        yield api
    qdrant.close()


def test_health_is_public_and_minimal(client) -> None:
    resp = client.get("/health")
    assert resp.status_code == 200
    assert resp.json() == {"status": "UP"}


@pytest.mark.parametrize(
    ("method", "path", "payload"),
    [
        ("GET", "/internal/ai/rag/stats", None),
        (
            "POST",
            "/internal/ai/rag/sync",
            {"documentId": "doc-1", "revision": 1, "published": True, "content": "content"},
        ),
        ("POST", "/internal/ai/rag/search", {"query": "content"}),
        ("POST", "/internal/ai/chat/stream", {"message": "hello"}),
        ("POST", "/internal/ai/speed-read/stream", {"newsId": "news-1", "title": "标题"}),
        ("POST", "/internal/ai/organize-document", {"filename": "a.md", "contentBase64": ""}),
        (
            "POST",
            "/internal/ai/hot-news/collect",
            {
                "sources": [
                    {
                        "sourceKey": "HN",
                        "sourceType": "JSON_API",
                        "sourceUrl": "https://hacker-news.firebaseio.com/v0",
                        "maxItems": 20,
                    }
                ]
            },
        ),
        (
            "POST",
            "/internal/ai/summarize",
            {"targetType": "DOCUMENT", "title": "标题", "content": "正文", "maxChars": 500},
        ),
    ],
)
def test_internal_endpoints_require_valid_token(client, method, path, payload) -> None:
    kwargs = {"json": payload} if payload is not None else {}
    assert client.request(method, path, **kwargs).status_code == 401
    assert client.request(method, path, headers={"X-Internal-Token": "wrong-token"}, **kwargs).status_code == 401


def test_hot_news_collect_uses_authenticated_internal_contract(client, monkeypatch) -> None:
    calls = []

    async def fake_collect(sources, blocked_keywords, llm_limit):
        calls.append((sources, blocked_keywords, llm_limit))
        return type("Result", (), {
            "items": [{"title": "归一化标题"}],
            "errors": {},
            "usage": llm_client.unavailable_usage(),
        })()

    monkeypatch.setattr(main, "collect_hot_news", fake_collect)
    payload = {
        "sources": [
            {
                "sourceKey": "CN",
                "sourceType": "RSS",
                "sourceUrl": "https://www.v2ex.com/index.xml",
                "maxItems": 20,
            }
        ],
        "blockedKeywords": ["spam"],
        "llmLimit": 5,
    }

    response = client.post("/internal/ai/hot-news/collect", headers=INTERNAL_HEADERS, json=payload)

    assert response.status_code == 200
    assert response.json() == {
        "items": [{"title": "归一化标题"}],
        "errors": {},
        "usage": llm_client.unavailable_usage(),
    }
    assert calls[0][0][0]["sourceKey"] == "CN"
    assert calls[0][1:] == (["spam"], 5)


def test_internal_token_is_required_and_rejects_weak_values(monkeypatch) -> None:
    monkeypatch.delenv("STUDYHUB_AI_INTERNAL_TOKEN", raising=False)
    with pytest.raises(ValidationError):
        Settings(_env_file=None)
    for token in ("", "short", "change-me-in-production-at-least-32-bytes-long", "replace-with-a-random-secret"):
        with pytest.raises(ValidationError):
            Settings(_env_file=None, internal_token=token)


def test_rag_index_and_chat_stream_returns_only_supplied_citations(client) -> None:
    idx = client.post(
        "/internal/ai/rag/sync",
        headers=INTERNAL_HEADERS,
        json={
            "documentId": "doc-spring",
            "revision": 1,
            "published": True,
            "title": "Spring Boot 3 多模块实战",
            "category": "后端架构",
            "content": "使用 Maven 多模块隔离 common domain infra app 四层架构。",
        },
    )
    assert idx.status_code == 200

    question = "Spring Boot 3 多模块怎么分层"
    hits = client.post("/internal/ai/rag/search", headers=INTERNAL_HEADERS, json={"query": question}).json()
    assert hits[0]["docId"] == "doc-spring"
    assert hits[0]["revision"] == 1
    unapproved = client.post(
        "/internal/ai/chat/stream", headers=INTERNAL_HEADERS, json={"message": question, "scope": "ALL"}
    )
    assert "doc-spring" not in unapproved.text

    resp = client.post(
        "/internal/ai/chat/stream",
        headers=INTERNAL_HEADERS,
        json={"message": question, "scope": "ALL", "citations": hits},
    )
    assert resp.status_code == 200
    body = resp.text
    assert "event: delta" in body
    assert "event: citations" in body
    assert "doc-spring" in body
    assert body.count("event: done") == 1


def test_organize_document_extracts_markdown_draft(client) -> None:
    md_bytes = "# Redis Stream 实战\n\n通过消费者组实现异步解耦。".encode("utf-8")
    resp = client.post(
        "/internal/ai/organize-document",
        headers=INTERNAL_HEADERS,
        json={
            "filename": "redis_stream.md",
            "contentBase64": base64.b64encode(md_bytes).decode("ascii"),
            "allowedCategories": DOC_CATEGORIES,
            "defaultCategory": DEFAULT_CATEGORY,
        },
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["suggestedTitle"] == "Redis Stream 实战"
    assert data["suggestedCategory"] == "数据库"
    assert "Redis Stream" in data["contentMd"]
    assert data["usage"] == llm_client.local_usage()


def test_organize_uses_request_categories_and_rejects_unknown_model_category(monkeypatch) -> None:
    fallback = doc_parser.organize_markdown_draft(
        "custom.md", b"plain text", ["自定义分类", "未分类"], "未分类"
    )
    assert fallback["suggestedCategory"] == "未分类"

    async def fake_llm(prompt):
        assert "自定义分类" in prompt
        return '{"suggestedTitle":"标题","suggestedCategory":"后端架构","suggestedTags":[],"contentMd":"# 正文"}', {
            "model": "test-model",
            "promptTokens": 11,
            "completionTokens": 7,
            "totalTokens": 18,
            "source": "PROVIDER",
            "latencyMs": 5,
        }

    monkeypatch.setattr(doc_parser, "chat_completion_with_usage", fake_llm)
    result = asyncio.run(
        doc_parser.organize_markdown_draft_with_llm(
            "custom.md", b"plain text", ["自定义分类", "未分类"], "未分类"
        )
    )
    assert result["suggestedCategory"] == "未分类"
    assert result["usage"]["source"] == "PROVIDER"
    assert result["usage"]["totalTokens"] == 18


def test_organize_document_rejects_invalid_and_oversized_base64(client, monkeypatch) -> None:
    invalid = client.post(
        "/internal/ai/organize-document",
        headers=INTERNAL_HEADERS,
        json={"filename": "a.md", "contentBase64": "%%%", "allowedCategories": DOC_CATEGORIES, "defaultCategory": DEFAULT_CATEGORY},
    )
    assert invalid.status_code == 422

    too_large_encoded = client.post(
        "/internal/ai/organize-document",
        headers=INTERNAL_HEADERS,
        json={"filename": "a.md", "contentBase64": "A" * (main.MAX_BASE64_LENGTH + 1), "allowedCategories": DOC_CATEGORIES, "defaultCategory": DEFAULT_CATEGORY},
    )
    assert too_large_encoded.status_code == 422

    monkeypatch.setattr(main, "MAX_UPLOAD_BYTES", 4)
    too_large_decoded = client.post(
        "/internal/ai/organize-document",
        headers=INTERNAL_HEADERS,
        json={"filename": "a.md", "contentBase64": base64.b64encode(b"12345").decode("ascii"), "allowedCategories": DOC_CATEGORIES, "defaultCategory": DEFAULT_CATEGORY},
    )
    assert too_large_decoded.status_code == 422


@pytest.mark.parametrize(
    "payload",
    [
        {"newsId": "news-1", "title": "a" * 301, "url": ""},
        {"newsId": "news-1", "title": "标题", "url": "https://example.com/" + "a" * 2048},
    ],
)
def test_speed_read_rejects_oversized_fields(client, payload) -> None:
    resp = client.post("/internal/ai/speed-read/stream", headers=INTERNAL_HEADERS, json=payload)
    assert resp.status_code == 422


def test_parsed_text_length_is_bounded() -> None:
    text = doc_parser.extract_text_from_upload("large.md", b"a" * (doc_parser.MAX_PARSED_TEXT_CHARS + 100))
    assert len(text) == doc_parser.MAX_PARSED_TEXT_CHARS


def test_rag_search_offloads_blocking_work(monkeypatch) -> None:
    async def invoke():
        event_loop_thread = threading.get_ident()
        worker_threads = []

        def fake_search(*args):
            worker_threads.append(threading.get_ident())
            return []

        monkeypatch.setattr(main.rag_store, "search", fake_search)
        await main.search_rag(main.RagSearchRequest(query="test"))
        return event_loop_thread, worker_threads

    event_loop_thread, worker_threads = asyncio.run(invoke())
    assert worker_threads and worker_threads[0] != event_loop_thread


def test_organize_document_offloads_parsing(monkeypatch) -> None:
    async def invoke():
        event_loop_thread = threading.get_ident()
        worker_threads = []

        def fake_extract(filename, raw_bytes):
            worker_threads.append(threading.get_ident())
            return "parsed content"

        async def fake_llm(prompt):
            return None, llm_client.unavailable_usage()

        monkeypatch.setattr(doc_parser, "extract_text_from_upload", fake_extract)
        monkeypatch.setattr(doc_parser, "chat_completion_with_usage", fake_llm)
        result = await doc_parser.organize_markdown_draft_with_llm(
            "a.md", b"raw", DOC_CATEGORIES, DEFAULT_CATEGORY
        )
        return event_loop_thread, worker_threads, result

    event_loop_thread, worker_threads, result = asyncio.run(invoke())
    assert worker_threads and worker_threads[0] != event_loop_thread
    assert result["contentMd"]
    assert result["usage"] == llm_client.local_usage()


async def _collect_stream(prompt: str, **kwargs) -> str:
    return "".join([chunk async for chunk in llm_client.stream_chat_completion(prompt, **kwargs)])


def test_stream_resets_partial_primary_output_before_fallback(monkeypatch) -> None:
    monkeypatch.setattr(settings, "openai_api_key", "primary-key")
    monkeypatch.setattr(settings, "fallback_api_key", "fallback-key")
    calls = []

    async def fake_provider(base_url, api_key, model, messages):
        calls.append(model)
        if model == settings.openai_model:
            yield llm_client._sse_event("delta", {"text": "primary-1"})
            yield llm_client._sse_event("delta", {"text": "primary-2"})
            raise RuntimeError("primary interrupted")
        yield llm_client._sse_event("delta", {"text": "fallback-1"})
        yield llm_client._sse_event("delta", {"text": "fallback-2"})

    monkeypatch.setattr(llm_client, "_stream_openai_compatible", fake_provider)
    body = asyncio.run(_collect_stream("question"))

    assert calls == [settings.openai_model, settings.fallback_model]
    assert body.count("event: reset") == 1
    assert body.index("event: reset") < body.index("fallback-1")
    assert "primary-1" in body and "fallback-2" in body
    assert "event: error" not in body
    assert body.count("event: done") == 1


def test_stream_emits_error_without_done_when_all_providers_fail(monkeypatch) -> None:
    monkeypatch.setattr(settings, "openai_api_key", "primary-key")
    monkeypatch.setattr(settings, "fallback_api_key", "fallback-key")

    async def fake_provider(base_url, api_key, model, messages):
        yield llm_client._sse_event("delta", {"text": f"{model}-partial"})
        raise RuntimeError("provider interrupted")

    monkeypatch.setattr(llm_client, "_stream_openai_compatible", fake_provider)
    body = asyncio.run(_collect_stream("question"))

    assert body.count("event: reset") == 2
    assert "event: error" in body
    assert "event: done" not in body


def test_rag_updates_remove_old_chunks_and_late_events_do_not_resurrect_document(client) -> None:
    md_content = "# 概览\n介绍集群架构。\n\n## Flume 采集\n使用 taildir source 采集电商日志到 Kafka。\n"
    idx = client.post(
        "/internal/ai/rag/sync",
        headers=INTERNAL_HEADERS,
        json={
            "documentId": "doc-bigdata",
            "revision": 1,
            "published": True,
            "title": "大数据实战",
            "category": "后端架构",
            "content": md_content,
        },
    )
    assert idx.status_code == 200
    assert idx.json()["chunks"] >= 2

    scope = {"query": "Flume 怎么采集日志", "docId": "doc-bigdata"}
    assert client.post("/internal/ai/rag/search", headers=INTERNAL_HEADERS, json=scope).json()
    updated = {"documentId": "doc-bigdata", "revision": 2, "published": True,
               "title": "新版数据采集", "content": "Spark 支持批处理。"}
    replay = client.post("/internal/ai/rag/sync", headers=INTERNAL_HEADERS, json=updated)
    assert replay.status_code == 200
    assert replay.json()["revision"] == 2
    hits = client.post("/internal/ai/rag/search", headers=INTERNAL_HEADERS, json={**scope, "query": "Spark 批处理"}).json()
    assert hits and all(hit["revision"] == 2 and "taildir" not in hit["snippet"] for hit in hits)

    unpublished = client.post(
        "/internal/ai/rag/sync", headers=INTERNAL_HEADERS, json={**updated, "revision": 3, "published": False}
    )
    assert unpublished.status_code == 200
    late = client.post("/internal/ai/rag/sync", headers=INTERNAL_HEADERS, json=updated)
    assert late.status_code == 200
    assert late.json()["revision"] == 3
    assert client.post("/internal/ai/rag/search", headers=INTERNAL_HEADERS, json=scope).json() == []
    assert client.get("/internal/ai/rag/stats", headers=INTERNAL_HEADERS).json() == {"docCount": 0, "chunkCount": 0}


def test_sync_skips_old_revision_before_lock_and_qdrant(client, monkeypatch) -> None:
    store = main.rag_store
    first = store.sync("doc-1", 1, True, "标题", "分类", "内容")

    def unexpected_lock(doc_id):
        pytest.fail("旧版本重放不应进入文档写锁")

    def unexpected_qdrant():
        pytest.fail("旧版本重放不应访问 Qdrant")

    monkeypatch.setattr(store, "_lock_for_document", unexpected_lock)
    monkeypatch.setattr(store, "_ensure_collection", unexpected_qdrant)
    assert store.sync("doc-1", 1, True, "标题", "分类", "内容") == first


def test_sync_compensates_partial_new_chunks_without_sqlite_write_lock(client, monkeypatch) -> None:
    store = main.rag_store
    store.sync("doc-1", 1, True, "旧标题", "分类", "旧内容")
    qdrant = store._client
    original_delete = qdrant.delete
    original_upsert = qdrant.upsert
    events = []

    def tracked_delete(*args, **kwargs):
        events.append("delete")
        return original_delete(*args, **kwargs)

    def failing_upsert(collection, points, **kwargs):
        if any(point.payload and point.payload.get("revision") == 2 for point in points):
            events.append("upsert")
            with closing(sqlite3.connect(store._db_path, timeout=0.1)) as probe:
                probe.execute("BEGIN IMMEDIATE")
                probe.rollback()
            original_upsert(collection, points[:1], **kwargs)
            raise RuntimeError("simulated partial upsert failure")
        return original_upsert(collection, points, **kwargs)

    monkeypatch.setattr(qdrant, "delete", tracked_delete)
    monkeypatch.setattr(qdrant, "upsert", failing_upsert)

    with pytest.raises(RuntimeError, match="simulated partial upsert failure"):
        store.sync("doc-1", 2, True, "新标题", "分类", "新内容")

    assert events[0] == "delete"
    assert "upsert" in events
    points, _ = qdrant.scroll(store._collection, limit=100, with_payload=True)
    assert all(not (point.payload and point.payload.get("docId") == "doc-1" and point.payload.get("revision") == 2)
               for point in points)
    with closing(store._connect()) as conn:
        assert conn.execute("SELECT revision FROM rag_index_revisions WHERE doc_id = 'doc-1'").fetchone() == (1,)

    monkeypatch.setattr(qdrant, "upsert", original_upsert)
    assert store.sync("doc-1", 2, True, "新标题", "分类", "新内容") == (2, 1)
    hits = store.search("新内容", doc_id="doc-1")
    assert hits and all(hit["revision"] == 2 for hit in hits)
