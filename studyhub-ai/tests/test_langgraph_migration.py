import asyncio
import threading
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient
from langchain_core.messages import AIMessage

from app import main
from app.config import Settings, settings
from app.services import doc_parser, llm_client
from app.services.workflows import chat_graph, organize_graph, rag_search_graph


class FakeChatOpenAI:
    """确定性异步模型，不创建 HTTP 客户端。"""

    instances = []
    scripts = {}

    def __init__(self, **kwargs):
        self.kwargs = kwargs
        self.model = kwargs["model"]
        self.inputs = []
        self.instances.append(self)

    async def astream(self, messages):
        self.inputs.append(messages)
        for item in self.scripts[self.model]:
            if isinstance(item, Exception):
                raise item
            yield item

    async def ainvoke(self, messages):
        self.inputs.append(messages)
        item = self.scripts[self.model]
        if isinstance(item, Exception):
            raise item
        return item


@pytest.fixture
def fake_model(monkeypatch):
    FakeChatOpenAI.instances = []
    FakeChatOpenAI.scripts = {}
    monkeypatch.setattr(llm_client, "ChatOpenAI", FakeChatOpenAI)
    monkeypatch.setattr(settings, "ai_llm_backend", "langchain")
    monkeypatch.setattr(settings, "openai_api_key", "primary-key")
    monkeypatch.setattr(settings, "fallback_api_key", "fallback-key")
    return FakeChatOpenAI


def chunk(text=None, content=None, usage_metadata=None, response_metadata=None):
    return SimpleNamespace(
        content=text if content is None else content,
        usage_metadata=usage_metadata,
        response_metadata=response_metadata or {},
    )


def events(items):
    return [(item.name, item.data) for item in items]


async def collect(prompt, **kwargs):
    return [item async for item in llm_client.stream_chat_events(prompt, **kwargs)]


def test_backend_settings_defaults_and_environment_overrides(monkeypatch):
    values = Settings(_env_file=None, internal_token="x" * 32)
    assert values.ai_llm_backend == "langchain"
    assert values.ai_orchestrator == "graph"
    monkeypatch.setenv("STUDYHUB_AI_LLM_BACKEND", "legacy")
    monkeypatch.setenv("STUDYHUB_AI_ORCHESTRATOR", "legacy")
    values = Settings(_env_file=None, internal_token="x" * 32)
    assert (values.ai_llm_backend, values.ai_orchestrator) == ("legacy", "legacy")
    with pytest.raises(ValueError):
        Settings(_env_file=None, internal_token="x" * 32, ai_llm_backend="unknown")
    with pytest.raises(ValueError):
        Settings(_env_file=None, internal_token="x" * 32, ai_orchestrator="unknown")


def test_langchain_model_options_and_text_only_blocks(fake_model):
    fake_model.scripts["model"] = [
        chunk(content=[
            {"type": "reasoning", "text": "secret reasoning"},
            {"type": "text", "text": "hello "},
            {"type": "tool_call", "text": "not正文"},
            {"type": "text", "text": "world"},
        ])
    ]
    monkey = settings
    old = monkey.openai_model
    monkey.openai_model = "model"
    try:
        result = asyncio.run(collect("question"))
    finally:
        monkey.openai_model = old
    assert [name for name, _ in events(result)] == ["delta", "usage", "done"]
    assert result[0].data == {"text": "hello world"}
    assert result[1].data["source"] == "ESTIMATED"
    assert result[1].data["completionTokens"] > 0
    options = fake_model.instances[0].kwargs
    assert options["use_responses_api"] is False
    assert options["stream_usage"] is True
    assert options["max_retries"] == 0
    assert options["timeout"] == 30


def test_empty_primary_uses_fallback(fake_model, monkeypatch):
    monkeypatch.setattr(settings, "openai_model", "primary")
    monkeypatch.setattr(settings, "fallback_model", "fallback")
    fake_model.scripts = {"primary": [], "fallback": [chunk("fallback answer")]}
    result = events(asyncio.run(collect("question")))
    assert [name for name, _ in result] == ["delta", "usage", "done"]
    assert result[0] == ("delta", {"text": "fallback answer"})
    assert result[1][1]["model"] == "fallback"
    assert result[1][1]["source"] == "ESTIMATED"
    assert [item.model for item in fake_model.instances] == ["primary", "fallback"]


def test_all_empty_streams_emit_error_without_done(fake_model, monkeypatch):
    monkeypatch.setattr(settings, "openai_model", "primary")
    monkeypatch.setattr(settings, "fallback_model", "fallback")
    fake_model.scripts = {"primary": [], "fallback": []}
    result = events(asyncio.run(collect("question")))
    assert [name for name, _ in result] == ["error"]


def test_fake_model_partial_failure_resets_then_fallback(fake_model, monkeypatch):
    monkeypatch.setattr(settings, "openai_model", "primary")
    monkeypatch.setattr(settings, "fallback_model", "fallback")
    fake_model.scripts = {
        "primary": [chunk("partial"), RuntimeError("interrupted")],
        "fallback": [chunk("complete")],
    }
    result = events(asyncio.run(collect("question")))
    assert [name for name, _ in result] == ["delta", "reset", "delta", "usage", "done"]
    assert result[0] == ("delta", {"text": "partial"})
    assert result[1] == ("reset", {})
    assert result[2] == ("delta", {"text": "complete"})
    assert result[3][1]["model"] == "fallback"
    assert result[3][1]["source"] == "ESTIMATED"


def test_history_is_last_eight_and_each_text_is_bounded(fake_model):
    fake_model.scripts[settings.openai_model] = [chunk("ok")]
    history = [
        {"role": "user", "content": f"{i}-" + "x" * 2100}
        for i in range(10)
    ] + [{"role": "system", "content": "ignore"}, {"role": "user", "content": " "}]
    asyncio.run(collect("current", history=history))
    messages = fake_model.instances[0].inputs[0]
    assert len(messages) == 8
    assert messages[1]["content"] == "4-" + "x" * 1998
    assert messages[2]["content"] == "5-" + "x" * 1998
    assert messages[-1] == {"role": "user", "content": "current"}


def test_nonstreaming_invoke_ignores_reasoning_and_uses_fallback(fake_model, monkeypatch):
    monkeypatch.setattr(settings, "openai_model", "primary")
    monkeypatch.setattr(settings, "fallback_model", "fallback")
    fake_model.scripts = {
        "primary": RuntimeError("down"),
        "fallback": AIMessage(content=[{"type": "reasoning", "text": "ignore"},
                                        {"type": "text", "text": "json"}]),
    }
    assert asyncio.run(llm_client.chat_completion_once("prompt")) == "json"
    assert len(fake_model.instances) == 2


def test_graph_and_legacy_stream_are_equivalent(fake_model):
    citations = [{"title": "only supplied", "snippet": "context", "section": "s",
                  "docId": "doc", "revision": 1, "category": "", "score": 1.0}]
    fake_model.scripts[settings.openai_model] = [chunk("answer")]
    legacy = asyncio.run(_collect_legacy(
        "question", citations=citations, history=[{"role": "user", "content": "prior"}]
    ))
    graph_events = asyncio.run(_collect_graph(chat_graph.stream_chat_events_graph,
                                              "question", citations=citations,
                                              history=[{"role": "user", "content": "prior"}]))
    assert "event: answer" not in legacy  # 文本必须位于 delta 的 data 中
    without_usage = lambda body: "".join(
        block for block in body.split("\n\n") if not block.startswith("event: usage")
    )
    assert without_usage(graph_events) == without_usage(legacy)
    assert legacy.count("event: usage") == 1
    assert legacy.count("event: done") == 1
    assert "doc" in legacy


async def _collect_legacy(*args, **kwargs):
    return "".join([item async for item in llm_client.stream_chat_completion(*args, **kwargs)])


async def _collect_graph(function, *args, **kwargs):
    return "".join([llm_client.encode_event(item) async for item in function(*args, **kwargs)])


def test_speed_read_graph_emits_same_custom_events(fake_model):
    from app.services.workflows.speed_read_graph import stream_speed_read_events_graph

    fake_model.scripts[settings.openai_model] = [chunk("three points")]
    body = asyncio.run(_collect_graph(stream_speed_read_events_graph, "Title", "https://example.com"))
    assert 'event: delta\ndata: {"text": "three points"}' in body
    assert body.count("event: done") == 1
    prompt = fake_model.instances[0].inputs[0][-1]["content"]
    assert "Title" in prompt and "https://example.com" in prompt


def test_rag_graph_offloads_search_to_thread(monkeypatch):
    loop_thread = threading.get_ident()
    worker_threads = []

    class Store:
        def search(self, query, limit, doc_id, category):
            worker_threads.append(threading.get_ident())
            return [{"docId": query}]

    result = asyncio.run(rag_search_graph.search_rag_graph("doc", 3, store=Store()))
    assert result == [{"docId": "doc"}]
    assert worker_threads and worker_threads[0] != loop_thread


def test_organize_graph_offloads_parse_and_keeps_rule_validation(monkeypatch):
    loop_thread = threading.get_ident()
    workers = []
    categories = ["数据库", "未分类"]
    default_category = "未分类"

    def fake_parse(filename, raw_bytes, allowed_categories, default_category):
        workers.append(threading.get_ident())
        return doc_parser._organize_from_text(
            filename, "# Redis\n\nraw", allowed_categories, default_category
        ), "# Redis\n\nraw"

    async def fake_llm(prompt):
        return '{"suggestedTitle":"LLM title","suggestedCategory":"database","suggestedTags":[],"contentMd":"# x"}', {
            "model": "test-model",
            "promptTokens": 10,
            "completionTokens": 5,
            "totalTokens": 15,
            "source": "PROVIDER",
            "latencyMs": 3,
        }

    monkeypatch.setattr(doc_parser, "_parse_and_build_fallback", fake_parse)
    monkeypatch.setattr(organize_graph, "chat_completion_with_usage", fake_llm)
    result = asyncio.run(
        organize_graph.organize_document_graph("a.md", b"raw", categories, default_category)
    )
    assert result["suggestedTitle"] == "LLM title"
    assert result["suggestedCategory"] == "数据库"
    assert result["suggestedTags"]
    assert result["usage"]["source"] == "PROVIDER"
    assert result["usage"]["totalTokens"] == 15
    assert workers and workers[0] != loop_thread

    async def invalid_llm(prompt):
        return "not json", {
            "model": "test-model",
            "promptTokens": 10,
            "completionTokens": 2,
            "totalTokens": 12,
            "source": "PROVIDER",
            "latencyMs": 3,
        }

    monkeypatch.setattr(organize_graph, "chat_completion_with_usage", invalid_llm)
    result = asyncio.run(
        organize_graph.organize_document_graph("a.md", b"raw", categories, default_category)
    )
    assert result["suggestedTitle"] == "Redis"
    assert result["usage"]["source"] == "PROVIDER"
    assert result["usage"]["totalTokens"] == 12


@pytest.mark.parametrize("orchestrator", ["graph", "legacy"])
def test_all_internal_endpoints_keep_authentication(orchestrator, monkeypatch):
    monkeypatch.setattr(settings, "ai_orchestrator", orchestrator)
    calls = [
        ("GET", "/internal/ai/rag/stats", None),
        ("POST", "/internal/ai/rag/sync", {"documentId": "d", "revision": 1, "published": False}),
        ("POST", "/internal/ai/rag/search", {"query": "q"}),
        ("POST", "/internal/ai/chat/stream", {"message": "q"}),
        ("POST", "/internal/ai/speed-read/stream", {"newsId": "n", "title": "t"}),
        ("POST", "/internal/ai/organize-document", {"filename": "a.md", "contentBase64": ""}),
        ("POST", "/internal/ai/summarize", {"targetType": "DOCUMENT", "content": "正文"}),
    ]
    with TestClient(main.app) as client:
        for method, path, payload in calls:
            kwargs = {"json": payload} if payload is not None else {}
            assert client.request(method, path, **kwargs).status_code == 401
            assert client.request(method, path, headers={"X-Internal-Token": "wrong"}, **kwargs).status_code == 401
