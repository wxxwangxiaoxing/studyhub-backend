import asyncio
import json
import os
import socket
from pathlib import Path

import httpx
import pytest

os.environ.setdefault("STUDYHUB_AI_INTERNAL_TOKEN", "test-internal-token-please-rotate-123456")

from app.services import hot_news_crawler as crawler

FIXTURES = Path(__file__).parent / "fixtures" / "hot_news"


@pytest.fixture(autouse=True)
def public_dns(monkeypatch):
    def resolve(host, port, *args, **kwargs):
        return [(socket.AF_INET, socket.SOCK_STREAM, 6, "", ("93.184.216.34", port))]

    monkeypatch.setattr(crawler.socket, "getaddrinfo", resolve)


def source(source_type, url, key="TEST", max_items=20):
    return {
        "sourceKey": key,
        "sourceLabel": "Fixture source",
        "sourceType": source_type,
        "sourceUrl": url,
        "maxItems": max_items,
    }


def run(sources, handler, **kwargs):
    async def invoke():
        async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
            return await crawler.collect_hot_news(sources, client=client, **kwargs)

    return asyncio.run(invoke())


@pytest.mark.parametrize(
    ("source_type", "url", "path", "fixture"),
    [
        ("HTML", "https://github.com/trending?since=daily", "/trending", "github_trending.html"),
        ("RSS", "https://www.v2ex.com/index.xml", "/index.xml", "v2ex.xml"),
    ],
)
def test_html_and_rss_fixtures(source_type, url, path, fixture):
    body = (FIXTURES / fixture).read_bytes()
    result = run([source(source_type, url)], lambda request: httpx.Response(200, content=body))

    assert not result.errors
    assert len(result.items) == 2
    assert result.items[0]["title"]
    assert result.items[0]["summary"]
    assert result.items[0]["tag"]
    assert result.items[0]["publishedAt"].endswith("Z")
    assert "utm_source" not in result.items[0]["url"]
    assert result.usage["source"] == "UNAVAILABLE"


def test_hacker_news_fetches_top_stories_concurrently_and_skips_bad_items():
    top = (FIXTURES / "hn_topstories.json").read_bytes()
    item = (FIXTURES / "hn_item.json").read_bytes()

    def handler(request):
        if request.url.path.endswith("topstories.json"):
            return httpx.Response(200, content=top)
        if request.url.path.endswith("/101.json"):
            return httpx.Response(200, content=item)
        return httpx.Response(404)

    result = run([source("JSON_API", "https://hacker-news.firebaseio.com/v0", "HN")], handler)

    assert not result.errors
    assert len(result.items) == 1
    assert result.items[0]["url"] == "https://example.com/projects/local-rag"
    assert result.items[0]["heat"] == "432 points"
    assert "local retrieval" in result.items[0]["summary"]


@pytest.mark.parametrize(
    "url",
    [
        "file:///etc/passwd",
        "ftp://example.com/file",
        "http://127.0.0.1/admin",
        "http://10.0.0.1/",
        "http://169.254.169.254/latest/meta-data",
        "http://[::1]/",
        "http://localhost:8000/",
        "http://service.internal/",
        "http://user:password@example.com/",
    ],
)
def test_public_url_validation_rejects_unsafe_targets(url):
    with pytest.raises(ValueError):
        crawler.validate_public_url(url)


def test_private_peer_is_rejected_unless_explicit_proxy_is_configured(monkeypatch):
    class FakeStream:
        def get_extra_info(self, key):
            return ("127.0.0.1", 12345)

    class FakeResponse:
        extensions = {"network_stream": FakeStream()}

    for name in ("HTTPS_PROXY", "HTTP_PROXY", "ALL_PROXY"):
        monkeypatch.delenv(name, raising=False)
    with pytest.raises(ValueError, match="非公网"):
        asyncio.run(crawler._assert_public_peer(FakeResponse()))

    monkeypatch.setenv("HTTPS_PROXY", "http://proxy.example:8080")
    asyncio.run(crawler._assert_public_peer(FakeResponse()))


def test_response_size_is_limited(monkeypatch):
    monkeypatch.setattr(crawler, "MAX_RESPONSE_BYTES", 8)

    async def invoke():
        async with httpx.AsyncClient(transport=httpx.MockTransport(
            lambda request: httpx.Response(200, content=b"123456789")
        )) as client:
            with pytest.raises(ValueError, match="大小限制"):
                await crawler._fetch(client, "https://example.com/large")

    asyncio.run(invoke())


def test_blocked_words_and_cross_source_deduplication():
    html = b"""<article class="Box-row"><h2><a href="/shared">Same Story</a></h2>
      <p>developer tools</p></article>"""

    def handler(request):
        if request.url.host == "github.com":
            return httpx.Response(200, content=html)
        return httpx.Response(200, content=b"""<?xml version="1.0"?><rss version="2.0"><channel>
          <item><title>Same Story</title><link>https://example.com/shared?utm_source=rss</link>
          <description>duplicate</description></item>
          <item><title>Blocked spam</title><link>https://example.com/spam</link>
          <description>blocked</description></item></channel></rss>""")

    result = run(
        [source("HTML", "https://github.com/trending", "GITHUB"), source("RSS", "https://example.com/feed", "CN")],
        handler,
        blocked_keywords=["spam", "广告"],
    )

    assert len(result.items) == 1
    assert result.items[0]["sourceKey"] == "GITHUB"


def test_llm_failure_keeps_rule_fallback():
    html = (FIXTURES / "github_trending.html").read_bytes()

    async def failing_llm(prompt):
        raise RuntimeError("provider unavailable")

    result = run(
        [source("HTML", "https://github.com/trending")],
        lambda request: httpx.Response(200, content=html),
        llm_limit=2,
        llm=failing_llm,
    )

    assert len(result.items) == 2
    assert result.items[0]["title"] == "openai / chatgpt"
    assert result.items[0]["tag"] == "GitHub"
    assert result.usage["source"] == "UNAVAILABLE"


def test_llm_enrichment_accepts_only_valid_entries():
    html = (FIXTURES / "github_trending.html").read_bytes()

    async def fake_llm(prompt):
        assert "openai / chatgpt" in prompt
        return "```json\n" + json.dumps([
            {"index": 0, "title": "ChatGPT 开发者工具", "summary": "中文摘要", "tag": "AI 工具"},
            {"index": 99, "title": "不应写入"},
        ], ensure_ascii=False) + "\n```"

    result = run(
        [source("HTML", "https://github.com/trending")],
        lambda request: httpx.Response(200, content=html),
        llm_limit=1,
        llm=fake_llm,
    )

    assert result.items[0]["title"] == "ChatGPT 开发者工具"
    assert result.items[0]["tag"] == "AI 工具"
    assert result.items[1]["title"] == "vuejs / core"
    assert result.usage["source"] == "ESTIMATED"
    assert result.usage["totalTokens"] > 0


def test_llm_enrichment_returns_provider_usage():
    html = (FIXTURES / "github_trending.html").read_bytes()
    expected_usage = {
        "model": "test-model",
        "promptTokens": 30,
        "completionTokens": 10,
        "totalTokens": 40,
        "source": "PROVIDER",
        "latencyMs": 4,
    }

    async def fake_llm(prompt):
        return json.dumps([
            {"index": 0, "title": "中文标题", "summary": "中文摘要", "tag": "AI"}
        ], ensure_ascii=False), expected_usage

    result = run(
        [source("HTML", "https://github.com/trending")],
        lambda request: httpx.Response(200, content=html),
        llm_limit=1,
        llm=fake_llm,
    )

    assert result.items[0]["title"] == "中文标题"
    assert result.usage == expected_usage


def test_one_source_failure_does_not_discard_other_sources():
    rss = (FIXTURES / "v2ex.xml").read_bytes()

    def handler(request):
        if request.url.host == "github.com":
            return httpx.Response(503)
        return httpx.Response(200, content=rss)

    result = run(
        [source("HTML", "https://github.com/trending", "GITHUB"), source("RSS", "https://www.v2ex.com/index.xml", "CN")],
        handler,
    )

    assert "GITHUB" in result.errors
    assert "HTTP 503" in result.errors["GITHUB"]
    assert len(result.items) == 2
