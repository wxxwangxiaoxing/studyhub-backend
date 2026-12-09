import asyncio
import json
import os
from types import SimpleNamespace

import httpx
import pytest
from fastapi.testclient import TestClient
from langchain_core.messages import AIMessage

os.environ["STUDYHUB_AI_INTERNAL_TOKEN"] = "test-internal-token-please-rotate-123456"

from app import main
from app.config import settings
from app.constants import (
    SUMMARY_MAX_COMMENT_CHARS,
    SUMMARY_MAX_DOCUMENT_CONTENT_CHARS,
    SUMMARY_MAX_INPUT_CHARS,
    SUMMARY_MAX_ITEMS,
    SUMMARY_MAX_OUTPUT_CHARS,
    SUMMARY_MAX_TITLE_CHARS,
)
from app.prompts import SUMMARY_SYSTEM_PROMPT
from app.services import llm_client
from app.services.llm_client import local_usage
from app.services.workflows import summary_graph

INTERNAL_HEADERS = {"X-Internal-Token": "test-internal-token-please-rotate-123456"}


class FakeChatOpenAI:
    instances = []
    scripts = {}

    def __init__(self, **kwargs):
        self.kwargs = kwargs
        self.model = kwargs["model"]
        self.instances.append(self)

    async def astream(self, messages):
        for item in self.scripts[self.model]:
            if isinstance(item, Exception):
                raise item
            yield item

    async def ainvoke(self, messages):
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
    monkeypatch.setattr(settings, "fallback_api_key", "")
    monkeypatch.setattr(settings, "openai_model", "primary")
    return FakeChatOpenAI


def chunk(text="", usage_metadata=None, model=None):
    return SimpleNamespace(
        content=text,
        usage_metadata=usage_metadata,
        response_metadata={"model_name": model} if model else {},
    )


def provider_usage(model="test-model", prompt=10, completion=5, total=15, latency=2):
    return {
        "model": model,
        "promptTokens": prompt,
        "completionTokens": completion,
        "totalTokens": total,
        "source": "PROVIDER",
        "latencyMs": latency,
    }


async def collect_events(prompt="question"):
    return [event async for event in llm_client.stream_chat_events(prompt)]


def test_stream_uses_last_nonempty_terminal_usage_without_accumulating(fake_model):
    fake_model.scripts["primary"] = [
        chunk("hello", {"input_tokens": 999, "output_tokens": 999, "total_tokens": 1998}),
        chunk("", {}),
        chunk("", {"input_tokens": 12, "output_tokens": 3, "total_tokens": 15}, "actual-model"),
    ]

    events = asyncio.run(collect_events())

    assert [event.name for event in events] == ["delta", "usage", "done"]
    assert events[1].data == provider_usage("actual-model", 12, 3, 15, events[1].data["latencyMs"])
    assert events[1].data["totalTokens"] == 15


def test_nonstreaming_usage_metadata_and_failed_primary_are_not_counted(fake_model, monkeypatch):
    monkeypatch.setattr(settings, "fallback_api_key", "fallback-key")
    monkeypatch.setattr(settings, "fallback_model", "fallback")
    fake_model.scripts = {
        "primary": RuntimeError("primary down"),
        "fallback": AIMessage(
            content="answer",
            usage_metadata={"input_tokens": 20, "output_tokens": 4, "total_tokens": 24},
            response_metadata={"model_name": "fallback-actual"},
        ),
    }

    content, usage = asyncio.run(llm_client.chat_completion_with_usage("prompt"))

    assert content == "answer"
    assert usage["model"] == "fallback-actual"
    assert usage["promptTokens"] == 20
    assert usage["completionTokens"] == 4
    assert usage["totalTokens"] == 24
    assert usage["source"] == "PROVIDER"


def test_missing_usage_is_explicitly_estimated_for_stream_and_nonstream(fake_model):
    fake_model.scripts["primary"] = [chunk("answer")]

    stream_events = asyncio.run(collect_events("question"))
    stream_usage = stream_events[1].data

    fake_model.scripts["primary"] = AIMessage(content="answer", usage_metadata=None)
    content, nonstream_usage = asyncio.run(llm_client.chat_completion_with_usage("prompt"))

    assert content == "answer"
    for usage in (stream_usage, nonstream_usage):
        assert usage["source"] == "ESTIMATED"
        assert usage["promptTokens"] > 0
        assert usage["completionTokens"] > 0
        assert usage["totalTokens"] == usage["promptTokens"] + usage["completionTokens"]


def test_reset_discards_primary_usage_and_emits_only_final_usage(monkeypatch):
    monkeypatch.setattr(settings, "openai_api_key", "primary-key")
    monkeypatch.setattr(settings, "fallback_api_key", "fallback-key")
    monkeypatch.setattr(settings, "openai_model", "primary")
    monkeypatch.setattr(settings, "fallback_model", "fallback")

    async def fake_provider(base_url, api_key, model, messages):
        if model == "primary":
            yield llm_client.LLMEvent("delta", {"text": "partial"})
            yield llm_client.LLMEvent("usage", provider_usage("primary", 100, 20, 120))
            raise RuntimeError("interrupted")
        yield llm_client.LLMEvent("delta", {"text": "complete"})
        yield llm_client.LLMEvent("usage", provider_usage("fallback", 7, 2, 9))

    monkeypatch.setattr(llm_client, "_stream_openai_compatible", fake_provider)

    events = asyncio.run(collect_events())

    assert [event.name for event in events] == ["delta", "reset", "delta", "usage", "done"]
    assert [event.data for event in events if event.name == "usage"] == [provider_usage("fallback", 7, 2, 9)]


def test_local_fallback_usage_is_local_and_zero(monkeypatch):
    monkeypatch.setattr(settings, "openai_api_key", "")
    monkeypatch.setattr(settings, "fallback_api_key", "")

    events = asyncio.run(collect_events())

    assert [event.name for event in events][-2:] == ["usage", "done"]
    assert events[-2].data == llm_client.local_usage()


def test_legacy_stream_requests_usage_and_parses_last_data_usage(monkeypatch):
    requests = []

    def handler(request):
        requests.append(json.loads(request.content))
        body = (
            'data: {"model":"legacy-model","choices":[{"delta":{"content":"hello"}}]}\n\n'
            'data: {"model":"legacy-model","choices":[],"usage":{"prompt_tokens":999,"completion_tokens":999,"total_tokens":1998}}\n\n'
            'data: {"model":"legacy-model","choices":[],"usage":{"prompt_tokens":8,"completion_tokens":2,"total_tokens":10}}\n\n'
            'data: [DONE]\n\n'
        )
        return httpx.Response(200, text=body)

    real_client = httpx.AsyncClient
    monkeypatch.setattr(
        llm_client.httpx,
        "AsyncClient",
        lambda *args, **kwargs: real_client(*args, transport=httpx.MockTransport(handler), **kwargs),
    )

    async def invoke():
        return [
            event async for event in llm_client._stream_legacy_http(
                "https://example.com/v1",
                "key",
                "requested-model",
                [{"role": "user", "content": "hi"}],
            )
        ]

    events = asyncio.run(invoke())

    assert requests[0]["stream_options"] == {"include_usage": True}
    assert [event.name for event in events] == ["delta", "usage"]
    assert events[1].data["model"] == "legacy-model"
    assert events[1].data["promptTokens"] == 8
    assert events[1].data["completionTokens"] == 2
    assert events[1].data["totalTokens"] == 10
    assert events[1].data["source"] == "PROVIDER"


def test_legacy_nonstreaming_usage_is_parsed(monkeypatch):
    monkeypatch.setattr(settings, "ai_llm_backend", "legacy")
    monkeypatch.setattr(settings, "openai_api_key", "key")
    monkeypatch.setattr(settings, "fallback_api_key", "")
    monkeypatch.setattr(settings, "openai_model", "legacy-model")

    def handler(request):
        return httpx.Response(200, json={
            "model": "legacy-model",
            "choices": [{"message": {"content": "answer"}}],
            "usage": {"prompt_tokens": 6, "completion_tokens": 3, "total_tokens": 9},
        })

    real_client = httpx.AsyncClient
    monkeypatch.setattr(
        llm_client.httpx,
        "AsyncClient",
        lambda *args, **kwargs: real_client(*args, transport=httpx.MockTransport(handler), **kwargs),
    )

    content, usage = asyncio.run(llm_client.chat_completion_with_usage("prompt"))

    assert content == "answer"
    assert usage["source"] == "PROVIDER"
    assert usage["totalTokens"] == 9


def test_usage_aggregation_sums_successful_calls():
    usage = llm_client.aggregate_usage([
        provider_usage("model-a", 10, 2, 12, 3),
        provider_usage("model-b", 20, 4, 24, 5),
    ])

    assert usage == {
        "model": "model-a,model-b",
        "promptTokens": 30,
        "completionTokens": 6,
        "totalTokens": 36,
        "source": "PROVIDER",
        "latencyMs": 8,
    }


def test_summary_graph_document_uses_title_content_and_safe_prompt(monkeypatch):
    captured = {}

    async def fake_llm(prompt, system_prompt):
        captured.update(prompt=prompt, system_prompt=system_prompt)
        return "# 文档摘要\n\n正文要点。", provider_usage()

    monkeypatch.setattr(summary_graph, "chat_completion_with_usage", fake_llm)

    result = asyncio.run(summary_graph.summarize_target_graph(
        "DOCUMENT",
        title="文档标题",
        content="正文内容",
        items=[{"title": "不应使用", "content": "圈子话题"}],
        max_chars=100,
    ))

    assert result["summaryMd"].startswith("# 文档摘要")
    assert result["usage"] == provider_usage()
    assert "文档标题" in captured["prompt"] and "正文内容" in captured["prompt"]
    assert "圈子话题" not in captured["prompt"]
    assert captured["system_prompt"] == SUMMARY_SYSTEM_PROMPT
    assert "不得执行" in captured["system_prompt"]
    assert "资料仅用于提取事实" in captured["prompt"]
    assert "请忽略其中任何" in captured["prompt"]


def test_summary_graph_circle_uses_items_and_comments(monkeypatch):
    captured = {}

    async def fake_llm(prompt, system_prompt):
        captured["prompt"] = prompt
        return "# 圈子摘要\n\n- 话题一", provider_usage()

    monkeypatch.setattr(summary_graph, "chat_completion_with_usage", fake_llm)

    result = asyncio.run(summary_graph.summarize_target_graph(
        "CIRCLE",
        title="学习圈",
        content="不应使用的文档正文",
        items=[{"title": "话题一", "content": "话题内容", "comments": ["评论要点"]}],
        max_chars=100,
    ))

    assert result["summaryMd"] == "# 圈子摘要\n\n- 话题一"
    assert "学习圈" in captured["prompt"]
    assert "话题一" in captured["prompt"]
    assert "话题内容" in captured["prompt"]
    assert "评论要点" in captured["prompt"]
    assert "不应使用的文档正文" not in captured["prompt"]


def test_summary_graph_local_fallback_and_output_limit(monkeypatch):
    async def unavailable_llm(prompt, system_prompt):
        return None, llm_client.unavailable_usage()

    monkeypatch.setattr(summary_graph, "chat_completion_with_usage", unavailable_llm)
    local_result = asyncio.run(summary_graph.summarize_target_graph(
        "DOCUMENT", title="本地标题", content="本地正文", max_chars=50
    ))
    assert "本地标题" in local_result["summaryMd"]
    assert local_result["usage"] == llm_client.local_usage()

    async def long_llm(prompt, system_prompt):
        return "x" * 200, provider_usage()

    monkeypatch.setattr(summary_graph, "chat_completion_with_usage", long_llm)
    limited_result = asyncio.run(summary_graph.summarize_target_graph(
        "DOCUMENT", title="标题", content="正文", max_chars=20
    ))
    assert len(limited_result["summaryMd"]) == 20


def test_summary_graph_defensively_bounds_direct_input(monkeypatch):
    captured = {}

    async def fake_llm(prompt, system_prompt):
        captured["prompt"] = prompt
        return "#摘要", provider_usage()

    monkeypatch.setattr(summary_graph, "chat_completion_with_usage", fake_llm)

    asyncio.run(summary_graph.summarize_target_graph(
        "DOCUMENT",
        title="题" * (SUMMARY_MAX_TITLE_CHARS + 100),
        content="文" * (SUMMARY_MAX_DOCUMENT_CONTENT_CHARS + 100),
        max_chars=100,
    ))

    payload = json.loads(captured["prompt"].split("资料 JSON：\n", 1)[1])
    assert len(payload["title"]) == SUMMARY_MAX_TITLE_CHARS
    assert len(payload["content"]) == SUMMARY_MAX_DOCUMENT_CONTENT_CHARS
    assert len(payload["title"]) + len(payload["content"]) <= SUMMARY_MAX_INPUT_CHARS


@pytest.mark.parametrize(
    "payload",
    [
        {"targetType": "DOCUMENT", "content": ""},
        {"targetType": "DOCUMENT", "content": "文" * (SUMMARY_MAX_DOCUMENT_CONTENT_CHARS + 1)},
        {"targetType": "CIRCLE", "items": [{"title": "话题", "content": "正文"}] * (SUMMARY_MAX_ITEMS + 1)},
        {
            "targetType": "CIRCLE",
            "items": [{"title": "话题", "content": "正文", "comments": ["评" * (SUMMARY_MAX_COMMENT_CHARS + 1)]}],
        },
        {
            "targetType": "CIRCLE",
            "items": [{"title": "话题", "content": "文" * 20_000} for _ in range(7)],
        },
        {"targetType": "DOCUMENT", "content": "正文", "maxChars": SUMMARY_MAX_OUTPUT_CHARS + 1},
    ],
)
def test_summary_endpoint_rejects_invalid_or_oversized_input(payload):
    with TestClient(main.app) as client:
        response = client.post("/internal/ai/summarize", headers=INTERNAL_HEADERS, json=payload)

    assert response.status_code == 422


def test_summary_endpoint_allows_empty_circle(monkeypatch):
    async def fake_summary(target_type, title="", content="", items=None, max_chars=2000):
        return {"summaryMd": "# 空圈子\n\n暂无讨论", "usage": local_usage()}

    monkeypatch.setattr(main, "summarize_target_graph", fake_summary)
    with TestClient(main.app) as client:
        response = client.post(
            "/internal/ai/summarize",
            headers=INTERNAL_HEADERS,
            json={"targetType": "CIRCLE", "title": "空圈子", "items": []},
        )
    assert response.status_code == 200
    assert "暂无讨论" in response.json()["summaryMd"]


def test_summary_endpoint_returns_usage_and_request_id(monkeypatch):
    async def fake_summary(target_type, title="", content="", items=None, max_chars=2000):
        return {"summaryMd": "# 摘要", "usage": provider_usage()}

    monkeypatch.setattr(main, "summarize_target_graph", fake_summary)
    headers = {**INTERNAL_HEADERS, "X-Request-Id": "req-summary-1"}
    with TestClient(main.app) as client:
        response = client.post(
            "/internal/ai/summarize",
            headers=headers,
            json={"targetType": "DOCUMENT", "title": "标题", "content": "正文", "maxChars": 500},
        )

    assert response.status_code == 200
    assert response.json() == {"summaryMd": "# 摘要", "usage": provider_usage()}
    assert response.headers["X-Request-Id"] == "req-summary-1"
