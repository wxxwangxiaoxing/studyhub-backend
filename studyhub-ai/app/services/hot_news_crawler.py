"""外部技术热榜抓取：公网 URL 校验、限量并发读取、规范化与规则降级。"""

from __future__ import annotations

import asyncio
import ipaddress
import json
import os
import re
import socket
from dataclasses import dataclass, field
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from html.parser import HTMLParser
from typing import Any, Callable
from urllib.parse import parse_qsl, urlencode, urljoin, urlsplit, urlunsplit

import feedparser
import httpx
from selectolax.lexbor import LexborHTMLParser

from app.services.llm_client import (
    aggregate_usage,
    chat_completion_with_usage,
    estimate_usage,
    unavailable_usage,
)

MAX_RESPONSE_BYTES = 1024 * 1024
MAX_SOURCE_ITEMS = 50
MAX_REDIRECTS = 3
REQUEST_TIMEOUT_SECONDS = 12.0
USER_AGENT = "StudyHub-HotNews/1.0 (external technical news collector)"
_TRACKING_PARAMS = {"fbclid", "gclid", "dclid", "mc_cid", "mc_eid", "ref", "source"}
_SUPPORTED_TYPES = {"HTML", "JSON_API", "RSS"}


class _TextExtractor(HTMLParser):
    def __init__(self) -> None:
        super().__init__()
        self.parts: list[str] = []
        self.hidden_depth = 0

    def handle_starttag(self, tag: str, attrs: list) -> None:
        if tag in {"script", "style"}:
            self.hidden_depth += 1

    def handle_endtag(self, tag: str) -> None:
        if tag in {"script", "style"} and self.hidden_depth:
            self.hidden_depth -= 1

    def handle_data(self, data: str) -> None:
        if not self.hidden_depth:
            self.parts.append(data)


def _clean_text(value: Any, limit: int) -> str:
    text = str(value or "")
    if "<" in text and ">" in text:
        parser = _TextExtractor()
        parser.feed(text)
        text = "".join(parser.parts)
    return re.sub(r"\s+", " ", text).strip()[:limit]


def _public_addresses(hostname: str, port: int) -> list[str]:
    try:
        literal = ipaddress.ip_address(hostname)
    except ValueError:
        literal = None
    if literal is not None:
        addresses = [str(literal)]
    else:
        lowered = hostname.lower().rstrip(".")
        if (
            lowered == "localhost"
            or lowered.endswith((".localhost", ".local", ".internal"))
            or "." not in lowered
        ):
            raise ValueError("热榜地址必须解析为公网主机")
        try:
            records = socket.getaddrinfo(hostname, port, type=socket.SOCK_STREAM)
        except OSError as exc:
            raise ValueError("热榜地址域名解析失败") from exc
        addresses = [record[4][0] for record in records]
    if not addresses:
        raise ValueError("热榜地址没有可用的公网 IP")
    for address in addresses:
        ip = ipaddress.ip_address(address)
        if not ip.is_global or ip.is_private or ip.is_loopback or ip.is_link_local or ip.is_reserved:
            raise ValueError("热榜地址禁止指向私网、本地或保留网段")
    return addresses


def validate_public_url(url: str) -> str:
    """拒绝非 HTTP(S)、凭证地址以及解析到非公网 IP 的 URL。"""
    try:
        parsed = urlsplit(url.strip())
        port = parsed.port or (443 if parsed.scheme == "https" else 80)
    except (ValueError, AttributeError) as exc:
        raise ValueError("热榜地址格式无效") from exc
    if parsed.scheme.lower() not in {"http", "https"} or not parsed.hostname:
        raise ValueError("热榜地址仅允许 HTTP/HTTPS")
    if parsed.username is not None or parsed.password is not None:
        raise ValueError("热榜地址不能包含用户凭证")
    _public_addresses(parsed.hostname, port)
    return urlunsplit((parsed.scheme.lower(), parsed.netloc.lower(), parsed.path or "/", parsed.query, ""))


def normalize_url(url: str) -> str:
    normalized = validate_public_url(url)
    parsed = urlsplit(normalized)
    query = [
        (key, value)
        for key, value in parse_qsl(parsed.query, keep_blank_values=True)
        if not key.lower().startswith("utm_") and key.lower() not in _TRACKING_PARAMS
    ]
    path = parsed.path or "/"
    if path != "/":
        path = path.rstrip("/")
    return urlunsplit((parsed.scheme, parsed.netloc, path, urlencode(query), ""))[:500]


def normalize_published_at(value: Any) -> str:
    if isinstance(value, datetime):
        parsed = value
    elif isinstance(value, (int, float)):
        parsed = datetime.fromtimestamp(value, tz=timezone.utc)
    else:
        text = str(value or "").strip()
        if not text:
            return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")
        try:
            parsed = datetime.fromisoformat(text.replace("Z", "+00:00"))
        except ValueError:
            try:
                parsed = parsedate_to_datetime(text)
            except (TypeError, ValueError) as exc:
                raise ValueError("热榜发布时间格式无效") from exc
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=timezone.utc)
    return parsed.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")


def _rule_tag(text: str) -> str:
    lowered = text.lower()
    rules = [
        (("ai", "llm", "agent", "mcp", "rag"), "AI 工程"),
        (("java", "spring", "python", "rust", "golang"), "编程语言"),
        (("database", "sql", "mysql", "postgres", "redis"), "数据库"),
        (("vue", "react", "frontend", "browser", "wasm"), "前端技术"),
        (("linux", "docker", "kubernetes", "cloud"), "基础设施"),
    ]
    tags = [tag for keywords, tag in rules if any(keyword in lowered for keyword in keywords)]
    return " / ".join(tags[:2]) or "技术资讯"


def _candidate(source: dict, title: Any, summary: Any, url: Any, heat: Any,
               published_at: Any, tag: Any = "") -> dict:
    clean_title = _clean_text(title, 255)
    if not clean_title:
        raise ValueError("热榜条目标题为空")
    clean_summary = _clean_text(summary, 2000) or clean_title
    clean_tag = _clean_text(tag, 64) or _rule_tag(f"{clean_title} {clean_summary}")
    return {
        "sourceKey": str(source.get("sourceKey", ""))[:64],
        "sourceLabel": _clean_text(source.get("sourceLabel") or source.get("name"), 64) or "技术热榜",
        "title": clean_title,
        "summary": clean_summary,
        "tag": clean_tag,
        "heat": _clean_text(heat, 64),
        "url": normalize_url(str(url)),
        "publishedAt": normalize_published_at(published_at),
    }


def _safe_error(exc: Exception) -> str:
    if isinstance(exc, ValueError):
        return str(exc)[:500]
    if isinstance(exc, httpx.TimeoutException):
        return "数据源请求超时"
    if isinstance(exc, httpx.HTTPStatusError):
        return f"数据源返回 HTTP {exc.response.status_code}"
    return f"数据源抓取失败（{type(exc).__name__}）"


async def _assert_public_peer(response: httpx.Response) -> None:
    # 真实连接额外校验已解析地址，缓解 DNS 重绑定；MockTransport 无 network_stream 时跳过。
    stream = response.extensions.get("network_stream")
    if stream is None:
        return
    try:
        address = stream.get_extra_info("server_addr")
        if address and not ipaddress.ip_address(address[0]).is_global:
            # 显式代理连接的 peer 是受控代理服务器，目标公网性已由 URL/DNS 与重定向校验保证。
            if os.getenv("HTTPS_PROXY") or os.getenv("HTTP_PROXY") or os.getenv("ALL_PROXY"):
                return
            raise ValueError("热榜连接禁止指向非公网地址")
    except (AttributeError, TypeError, ValueError) as exc:
        if isinstance(exc, ValueError) and "非公网" in str(exc):
            raise
        return


async def _fetch(client: httpx.AsyncClient, url: str) -> tuple[bytes, str]:
    current = validate_public_url(url)
    for _ in range(MAX_REDIRECTS + 1):
        async with client.stream("GET", current, headers={"User-Agent": USER_AGENT, "Accept": "*/*"},
                                 follow_redirects=False) as response:
            await _assert_public_peer(response)
            if response.status_code in {301, 302, 303, 307, 308}:
                location = response.headers.get("location")
                if not location:
                    raise ValueError("数据源重定向缺少地址")
                current = validate_public_url(urljoin(current, location))
                continue
            response.raise_for_status()
            length = response.headers.get("content-length")
            if length and length.isdigit() and int(length) > MAX_RESPONSE_BYTES:
                raise ValueError("数据源响应超过大小限制")
            body = bytearray()
            async for chunk in response.aiter_bytes():
                body.extend(chunk)
                if len(body) > MAX_RESPONSE_BYTES:
                    raise ValueError("数据源响应超过大小限制")
            return bytes(body), current
    raise ValueError("数据源重定向次数超过限制")


def _parse_hacker_news(source: dict, payload: Any) -> list[dict]:
    if not isinstance(payload, dict) or not payload.get("title"):
        return []
    item_id = payload.get("id")
    url = payload.get("url") or f"https://news.ycombinator.com/item?id={item_id}"
    return [_candidate(
        source,
        payload.get("title"),
        payload.get("text") or payload.get("title"),
        url,
        f"{payload.get('score') or 0} points",
        payload.get("time"),
        "Hacker News",
    )]


async def _collect_hacker_news(client: httpx.AsyncClient, source: dict, max_items: int) -> list[dict]:
    base = str(source["sourceUrl"]).rstrip("/")
    body, _ = await _fetch(client, f"{base}/topstories.json")
    story_ids = json.loads(body)
    if not isinstance(story_ids, list):
        raise ValueError("Hacker News 热榜格式无效")
    semaphore = asyncio.Semaphore(8)

    async def load(story_id: Any) -> list[dict]:
        if not isinstance(story_id, int):
            return []
        async with semaphore:
            try:
                item_body, _ = await _fetch(client, f"{base}/item/{story_id}.json")
                return _parse_hacker_news(source, json.loads(item_body))
            except Exception:
                return []

    groups = await asyncio.gather(*(load(story_id) for story_id in story_ids[:max_items]))
    items = [item for group in groups for item in group]
    if story_ids and not items:
        raise ValueError("Hacker News 热榜条目抓取失败")
    return items


def _parse_github(source: dict, body: bytes) -> list[dict]:
    tree = LexborHTMLParser(body)
    items = []
    for row in tree.css("article.Box-row"):
        link = row.css_first("h2 a")
        if link is None:
            continue
        description = row.css_first("p")
        stars = row.css_first("a[href$='/stargazers']")
        items.append(_candidate(
            source,
            link.text(strip=True),
            description.text(strip=True) if description is not None else link.text(strip=True),
            urljoin(str(source["sourceUrl"]), link.attributes.get("href", "")),
            stars.text(strip=True) if stars is not None else "Trending",
            datetime.now(timezone.utc),
            "GitHub",
        ))
    if not items:
        raise ValueError("GitHub Trending 未解析到热榜条目")
    return items


def _parse_rss(source: dict, body: bytes) -> list[dict]:
    feed = feedparser.parse(body)
    if feed.bozo and not feed.entries:
        raise ValueError("RSS 响应解析失败")
    items = []
    for entry in feed.entries:
        published = entry.get("published_parsed") or entry.get("updated_parsed")
        if published:
            published = datetime(*published[:6], tzinfo=timezone.utc)
        items.append(_candidate(
            source,
            entry.get("title"),
            entry.get("summary") or entry.get("description") or entry.get("title"),
            entry.get("link"),
            "",
            published or datetime.now(timezone.utc),
            "技术社区",
        ))
    return items


async def _collect_source(client: httpx.AsyncClient, source: dict) -> list[dict]:
    source_type = str(source.get("sourceType", "")).upper()
    if source_type not in _SUPPORTED_TYPES:
        raise ValueError("不支持的热榜源类型")
    max_items = max(1, min(MAX_SOURCE_ITEMS, int(source.get("maxItems") or 20)))
    if source_type == "JSON_API":
        items = await _collect_hacker_news(client, source, max_items)
    else:
        body, _ = await _fetch(client, str(source["sourceUrl"]))
        items = _parse_github(source, body) if source_type == "HTML" else _parse_rss(source, body)
    return items[:max_items]


def _keyword_list(values: list[str] | str | None) -> list[str]:
    if isinstance(values, str):
        values = re.split(r"[,，\n]", values)
    return [value.strip().lower() for value in (values or []) if value and value.strip()]


def _is_blocked(item: dict, keywords: list[str]) -> bool:
    text = f"{item['title']} {item['summary']} {item['tag']}".lower()
    return any(keyword in text for keyword in keywords)


def _deduplicate(items: list[dict]) -> list[dict]:
    seen_urls: set[str] = set()
    seen_titles: set[str] = set()
    result = []
    for item in items:
        title_key = re.sub(r"[\W_]+", "", item["title"].lower())
        if item["url"] in seen_urls or title_key in seen_titles:
            continue
        seen_urls.add(item["url"])
        seen_titles.add(title_key)
        result.append(item)
    return result


async def _enrich_with_llm(items: list[dict], limit: int,
                           llm: Callable[..., Any] | None) -> dict:
    selected = items[:max(0, min(limit, len(items)))]
    if not selected:
        return unavailable_usage()
    prompt_items = [
        {"index": index, "title": item["title"], "summary": item["summary"], "tag": item["tag"]}
        for index, item in enumerate(selected)
    ]
    prompt = (
        "请把以下技术热榜整理为简洁中文。只返回 JSON 数组，每项包含 index、title、summary、tag；"
        "title 不超过 80 字，summary 不超过 160 字，tag 不超过 20 字，不改变事实。\n"
        + json.dumps(prompt_items, ensure_ascii=False)
    )
    usage = unavailable_usage()
    try:
        result = await (llm or chat_completion_with_usage)(prompt)
        if isinstance(result, tuple) and len(result) == 2:
            raw, reported_usage = result
            usage = reported_usage if isinstance(reported_usage, dict) else unavailable_usage()
        else:
            raw = result
            # 旧注入调用方只返回正文，没有提供商 metadata，必须标记为估算值。
            usage = estimate_usage("", prompt, raw.strip() if isinstance(raw, str) else "", 0)
        usage = aggregate_usage([usage])
        if not isinstance(raw, str) or not raw.strip():
            return usage
        text = raw.strip().removeprefix("```json").removeprefix("```").removesuffix("```").strip()
        enriched = json.loads(text)
        if not isinstance(enriched, list):
            return usage
        by_index = {entry.get("index"): entry for entry in enriched if isinstance(entry, dict)}
        for index, item in enumerate(selected):
            entry = by_index.get(index, {})
            for field, limit in (("title", 255), ("summary", 2000), ("tag", 64)):
                value = _clean_text(entry.get(field), limit)
                if value:
                    item[field] = value
        return usage
    except Exception:
        # 模型不可用或输出非法时保留规则规范化结果；已返回的 usage 仍保留。
        return usage


@dataclass(frozen=True)
class CollectionResult:
    items: list[dict]
    errors: dict[str, str]
    usage: dict = field(default_factory=unavailable_usage)


async def collect_hot_news(sources: list[dict], blocked_keywords: list[str] | str | None = None,
                           llm_limit: int = 0, client: httpx.AsyncClient | None = None,
                           llm: Callable[..., Any] | None = None) -> CollectionResult:
    """并发抓取所有源；单源失败隔离，返回跨源去重后的候选。"""
    keywords = _keyword_list(blocked_keywords)
    owns_client = client is None
    http_client = client or httpx.AsyncClient(
        timeout=httpx.Timeout(REQUEST_TIMEOUT_SECONDS), headers={"User-Agent": USER_AGENT}
    )
    try:
        results = await asyncio.gather(
            *(_collect_source(http_client, source) for source in sources),
            return_exceptions=True,
        )
    finally:
        if owns_client:
            await http_client.aclose()

    items: list[dict] = []
    errors: dict[str, str] = {}
    for source, result in zip(sources, results):
        key = str(source.get("sourceKey", ""))[:64]
        if isinstance(result, Exception):
            errors[key] = _safe_error(result)
        else:
            items.extend(item for item in result if not _is_blocked(item, keywords))
    items = _deduplicate(items)
    usage = await _enrich_with_llm(items, llm_limit, llm)
    items = [item for item in items if not _is_blocked(item, keywords)]
    return CollectionResult(items, errors, usage)
