import json
import logging
import time
from collections.abc import Mapping
from dataclasses import dataclass
from typing import Any, AsyncIterator, List

import httpx
from langchain_openai import ChatOpenAI

from app.config import settings
from app.constants import (
    EVENT_CITATIONS,
    EVENT_DELTA,
    EVENT_DONE,
    EVENT_ERROR,
    EVENT_RESET,
    EVENT_USAGE,
    HTTP_CONTENT_TYPE_JSON,
    LLMEventName,
    MESSAGE_ROLE_ASSISTANT,
    MESSAGE_ROLE_SYSTEM,
    MESSAGE_ROLE_USER,
    OPENAI_CHAT_COMPLETIONS_PATH,
    OPENAI_RESPONSE_DELTA_FIELD,
    PROVIDER_BAILIAN_FALLBACK,
    PROVIDER_PRIMARY,
    USAGE_SOURCE_ESTIMATED,
    USAGE_SOURCE_LOCAL,
    USAGE_SOURCE_PROVIDER,
    USAGE_SOURCE_UNAVAILABLE,
)
from app.prompts import CHAT_SYSTEM_PROMPT, ORGANIZE_SYSTEM_PROMPT
from app.services.sse import encode_event, sse_event

logger = logging.getLogger(__name__)


def _token_count(value: Any) -> int | None:
    if value is None or isinstance(value, bool):
        return None
    try:
        return max(0, int(value))
    except (TypeError, ValueError, OverflowError):
        return None


def _metadata_value(metadata: Any, *names: str) -> Any:
    for name in names:
        if isinstance(metadata, Mapping) and name in metadata:
            return metadata[name]
        if hasattr(metadata, name):
            return getattr(metadata, name)
    return None


def _provider_usage(metadata: Any, model: str, latency_ms: int) -> dict | None:
    """将 LangChain/OpenAI 兼容 metadata 转为统一结构，不累加流式分片。"""
    if not metadata:
        return None
    prompt_tokens = _token_count(_metadata_value(metadata, "input_tokens", "prompt_tokens", "promptTokens"))
    completion_tokens = _token_count(_metadata_value(metadata, "output_tokens", "completion_tokens", "completionTokens"))
    total_tokens = _token_count(_metadata_value(metadata, "total_tokens", "totalTokens"))
    if prompt_tokens is None and completion_tokens is None and total_tokens is None:
        return None
    prompt_tokens = prompt_tokens or 0
    completion_tokens = completion_tokens or 0
    if total_tokens is None:
        total_tokens = prompt_tokens + completion_tokens
    metadata_model = _metadata_value(metadata, "model")
    return {
        "model": str(metadata_model or model),
        "promptTokens": prompt_tokens,
        "completionTokens": completion_tokens,
        "totalTokens": total_tokens,
        "source": USAGE_SOURCE_PROVIDER,
        "latencyMs": max(0, int(latency_ms)),
    }


def unavailable_usage(model: str = "") -> dict:
    return {
        "model": model,
        "promptTokens": 0,
        "completionTokens": 0,
        "totalTokens": 0,
        "source": USAGE_SOURCE_UNAVAILABLE,
        "latencyMs": 0,
    }


def local_usage() -> dict:
    return {
        "model": "local",
        "promptTokens": 0,
        "completionTokens": 0,
        "totalTokens": 0,
        "source": USAGE_SOURCE_LOCAL,
        "latencyMs": 0,
    }


def _estimate_tokens(text: str) -> int:
    """轻量字符估算：CJK 约 1 token/字，其他文本约 4 字符/token。"""
    if not text:
        return 0
    cjk_count = sum("\u4e00" <= char <= "\u9fff" for char in text)
    other_count = len(text) - cjk_count
    return cjk_count + (other_count + 3) // 4


def estimate_usage(model: str, prompt: Any, completion: str, latency_ms: int) -> dict:
    """仅在提供商未返回 usage 时使用，并明确标记为 ESTIMATED。"""
    prompt_text = prompt if isinstance(prompt, str) else json.dumps(prompt, ensure_ascii=False, default=str)
    prompt_tokens = _estimate_tokens(prompt_text)
    completion_tokens = _estimate_tokens(completion)
    return {
        "model": model,
        "promptTokens": prompt_tokens,
        "completionTokens": completion_tokens,
        "totalTokens": prompt_tokens + completion_tokens,
        "source": USAGE_SOURCE_ESTIMATED,
        "latencyMs": max(0, int(latency_ms)),
    }


def aggregate_usage(usages: list[dict], model: str = "") -> dict:
    """聚合多次成功调用的 usage；含估算值时保持 ESTIMATED 来源。"""
    valid = [usage for usage in usages if isinstance(usage, dict)]
    if not valid:
        return unavailable_usage(model)
    sources = {usage.get("source") for usage in valid}
    if sources == {USAGE_SOURCE_PROVIDER}:
        source = USAGE_SOURCE_PROVIDER
    elif sources == {USAGE_SOURCE_LOCAL}:
        source = USAGE_SOURCE_LOCAL
    elif sources == {USAGE_SOURCE_UNAVAILABLE}:
        source = USAGE_SOURCE_UNAVAILABLE
    else:
        source = USAGE_SOURCE_ESTIMATED
    models = list(dict.fromkeys(str(usage.get("model") or "") for usage in valid if usage.get("model")))
    return {
        "model": ",".join(models) or model,
        "promptTokens": sum(_token_count(usage.get("promptTokens")) or 0 for usage in valid),
        "completionTokens": sum(_token_count(usage.get("completionTokens")) or 0 for usage in valid),
        "totalTokens": sum(_token_count(usage.get("totalTokens")) or 0 for usage in valid),
        "source": source,
        "latencyMs": sum(_token_count(usage.get("latencyMs")) or 0 for usage in valid),
    }


def _looks_like_usage(data: dict) -> bool:
    return any(
        key in data
        for key in ("promptTokens", "completionTokens", "totalTokens", "prompt_tokens", "completion_tokens", "total_tokens")
    )


@dataclass(frozen=True)
class LLMEvent:
    """与传输无关的 LLM 领域事件。"""

    name: LLMEventName
    data: dict


def _build_messages(
    prompt: str,
    system_prompt: str,
    history: List[dict] | None = None,
) -> List[dict]:
    messages: List[dict] = [{"role": MESSAGE_ROLE_SYSTEM, "content": system_prompt}]
    if history:
        for msg in history[-settings.llm_history_limit:]:
            role = msg.get("role")
            content = msg.get("content")
            if role in (MESSAGE_ROLE_USER, MESSAGE_ROLE_ASSISTANT) and isinstance(content, str) and content.strip():
                messages.append({
                    "role": role,
                    "content": content.strip()[:settings.llm_history_text_max_chars],
                })
    messages.append({"role": MESSAGE_ROLE_USER, "content": prompt})
    return messages


def _sse_event(event: str, data: dict) -> str:
    """保留旧调用方的兼容编码入口。"""
    return sse_event(event, data)


def _extract_text(content: Any) -> str:
    """只提取文本块，忽略 reasoning、tool_calls 等非正文内容。"""
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        parts = []
        for block in content:
            if isinstance(block, str):
                parts.append(block)
            elif isinstance(block, dict) and block.get("type") == "text":
                text = block.get("text")
                if isinstance(text, str):
                    parts.append(text)
        return "".join(parts)
    return ""


def _chat_model(base_url: str, api_key: str, model: str) -> ChatOpenAI:
    return ChatOpenAI(
        model=model,
        api_key=api_key,
        base_url=base_url,
        use_responses_api=False,
        stream_usage=True,
        max_retries=0,
        timeout=settings.llm_timeout_seconds,
    )


async def _stream_langchain(
    base_url: str,
    api_key: str,
    model: str,
    messages: List[dict],
) -> AsyncIterator[LLMEvent]:
    started = time.perf_counter()
    emitted = False
    output_parts: list[str] = []
    usage_metadata = None
    response_model = model
    async for chunk in _chat_model(base_url, api_key, model).astream(messages):
        chunk_metadata = getattr(chunk, "response_metadata", None)
        chunk_model = _metadata_value(chunk_metadata, "model_name", "model")
        if chunk_model:
            response_model = str(chunk_model)
        chunk_usage = getattr(chunk, "usage_metadata", None)
        if chunk_usage:
            # usage 只在终止 chunk 出现；保留最后一个非空值，不能逐块累加。
            usage_metadata = chunk_usage
        text = _extract_text(chunk.content)
        if text:
            emitted = True
            output_parts.append(text)
            yield LLMEvent(EVENT_DELTA, {"text": text})
    # 空流由上层按 provider 失败处理，以便继续尝试备用模型。
    if not emitted:
        return
    latency_ms = int((time.perf_counter() - started) * 1000)
    usage = _provider_usage(usage_metadata, response_model, latency_ms)
    if usage is None:
        usage = estimate_usage(response_model, messages, "".join(output_parts), latency_ms)
    yield LLMEvent(EVENT_USAGE, usage)


async def _stream_legacy_http(
    base_url: str,
    api_key: str,
    model: str,
    messages: List[dict],
) -> AsyncIterator[LLMEvent]:
    headers = {
        "Authorization": f"Bearer {api_key}",
        "Content-Type": HTTP_CONTENT_TYPE_JSON,
    }
    payload = {
        "model": model,
        "stream": True,
        "messages": messages,
        "stream_options": {"include_usage": True},
    }
    completed = False
    emitted = False
    output_parts: list[str] = []
    usage_metadata = None
    response_model = model
    started = time.perf_counter()
    async with httpx.AsyncClient(timeout=settings.llm_timeout_seconds) as client:
        async with client.stream(
            "POST",
            f"{base_url.rstrip('/')}{OPENAI_CHAT_COMPLETIONS_PATH}",
            headers=headers,
            json=payload,
        ) as resp:
            resp.raise_for_status()
            async for line in resp.aiter_lines():
                if not line.startswith("data:"):
                    continue
                data_str = line[5:].strip()
                if data_str == "[DONE]":
                    completed = True
                    break
                if not data_str:
                    continue
                chunk = json.loads(data_str)
                if chunk.get("model"):
                    response_model = str(chunk["model"])
                if chunk.get("usage"):
                    usage_metadata = chunk["usage"]
                choices = chunk.get("choices") or [{}]
                delta = choices[0].get(OPENAI_RESPONSE_DELTA_FIELD, {}).get("content")
                if delta:
                    emitted = True
                    output_parts.append(delta)
                    yield LLMEvent(EVENT_DELTA, {"text": delta})
    if not completed:
        raise RuntimeError("模型服务在发送 [DONE] 前中断了响应流")
    if not emitted:
        return
    latency_ms = int((time.perf_counter() - started) * 1000)
    usage = _provider_usage(usage_metadata, response_model, latency_ms)
    if usage is None:
        usage = estimate_usage(response_model, messages, "".join(output_parts), latency_ms)
    yield LLMEvent(EVENT_USAGE, usage)


async def _stream_openai_compatible(
    base_url: str,
    api_key: str,
    model: str,
    messages: List[dict],
) -> AsyncIterator[LLMEvent]:
    """LLM 后端分派入口；legacy 开关可恢复原 HTTP 实现。"""
    stream = (
        _stream_legacy_http
        if settings.ai_llm_backend == "legacy"
        else _stream_langchain
    )
    async for event in stream(base_url, api_key, model, messages):
        yield event


def _providers() -> list[tuple[str, str, str, str]]:
    return [
        (PROVIDER_PRIMARY, settings.openai_base_url, settings.openai_api_key, settings.openai_model),
        (PROVIDER_BAILIAN_FALLBACK, settings.fallback_base_url, settings.fallback_api_key, settings.fallback_model),
    ]


async def stream_chat_events(
    prompt: str,
    system_prompt: str = CHAT_SYSTEM_PROMPT,
    citations: List[dict] | None = None,
    history: List[dict] | None = None,
) -> AsyncIterator[LLMEvent]:
    """主备切换与本地降级的领域事件流，供 legacy 与 graph 共用。"""
    messages = _build_messages(prompt, system_prompt, history)
    delivered = False
    attempted_provider = False
    output_since_reset = False
    for name, base_url, api_key, model in _providers():
        if not api_key:
            continue
        attempted_provider = True
        provider_emitted = False
        provider_usage = None
        provider_output: list[str] = []
        started = time.perf_counter()
        try:
            async for event in _stream_openai_compatible(base_url, api_key, model, messages):
                # 兼容旧测试/调用方直接注入 SSE 字符串的 provider。
                if isinstance(event, str):
                    current_event = ""
                    for line in event.splitlines():
                        if line.startswith("event:"):
                            current_event = line[6:].strip()
                            continue
                        if not line.startswith("data:"):
                            continue
                        data = json.loads(line[5:].strip())
                        if current_event == EVENT_USAGE:
                            provider_usage = data.get("usage", data)
                        elif _looks_like_usage(data) and not data.get("text"):
                            provider_usage = data
                        elif data.get("text"):
                            text = data["text"]
                            provider_emitted = True
                            output_since_reset = True
                            provider_output.append(text)
                            yield LLMEvent(EVENT_DELTA, {"text": text})
                    continue
                if event.name == EVENT_USAGE:
                    # 先缓存，只有 provider 完整成功后才发送；reset 时丢弃。
                    provider_usage = event.data
                    continue
                provider_emitted = True
                output_since_reset = True
                text = event.data.get("text") if isinstance(event.data, dict) else None
                if isinstance(text, str):
                    provider_output.append(text)
                yield event
            if provider_emitted:
                if not isinstance(provider_usage, dict):
                    latency_ms = int((time.perf_counter() - started) * 1000)
                    provider_usage = estimate_usage(model, messages, "".join(provider_output), latency_ms)
                delivered = True
                yield LLMEvent(EVENT_USAGE, provider_usage)
                break
            logger.warning("LLM provider %s (%s) returned an empty stream, trying next fallback", name, model)
        except Exception as exc:
            logger.warning("LLM provider %s (%s) failed, trying next fallback: %s", name, model, exc)
            if provider_emitted:
                yield LLMEvent(EVENT_RESET, {})
                output_since_reset = False

    if not delivered and attempted_provider:
        if output_since_reset:
            yield LLMEvent(EVENT_RESET, {})
        yield LLMEvent(EVENT_ERROR, {"message": "所有 AI 模型提供商均不可用，请稍后重试"})
        return

    if not delivered:
        fallback_parts = [
            f"针对你的问题「{prompt[:60]}」，小星助手为你梳理核心要点：\n\n",
            "1. **核心思路**：建议先确认模块边界与输入输出契约，再结合文档示例分步验证。\n",
            "2. **工程实践**：保持参数校验、权限边界与异常状态码一致。\n",
        ]
        if citations:
            titles = "、".join(c["title"] for c in citations)
            fallback_parts.append(f"\n已为你关联站内知识库文档：《{titles}》。")
        for part in fallback_parts:
            yield LLMEvent(EVENT_DELTA, {"text": part})
        yield LLMEvent(EVENT_USAGE, local_usage())

    if citations:
        yield LLMEvent(EVENT_CITATIONS, {"items": citations})
    yield LLMEvent(EVENT_DONE, {})


async def stream_chat_completion(
    prompt: str,
    system_prompt: str = CHAT_SYSTEM_PROMPT,
    citations: List[dict] | None = None,
    history: List[dict] | None = None,
) -> AsyncIterator[str]:
    """legacy 编排与现有调用方的 SSE 兼容入口。"""
    async for event in stream_chat_events(prompt, system_prompt, citations, history):
        yield encode_event(event)


async def chat_completion_with_usage(
    prompt: str,
    system_prompt: str = ORGANIZE_SYSTEM_PROMPT,
) -> tuple[str | None, dict]:
    """非流式主备调用，返回最终成功请求的正文与真实/明确标记的 usage。"""
    messages = _build_messages(prompt, system_prompt, None)
    last_model = ""
    for name, base_url, api_key, model in _providers():
        if not api_key:
            continue
        last_model = model
        started = time.perf_counter()
        try:
            if settings.ai_llm_backend == "legacy":
                async with httpx.AsyncClient(timeout=settings.llm_timeout_seconds) as client:
                    resp = await client.post(
                        f"{base_url.rstrip('/')}{OPENAI_CHAT_COMPLETIONS_PATH}",
                        headers={
                            "Authorization": f"Bearer {api_key}",
                            "Content-Type": HTTP_CONTENT_TYPE_JSON,
                        },
                        json={"model": model, "messages": messages},
                    )
                    resp.raise_for_status()
                    data = resp.json()
                choices = data.get("choices") or [{}]
                content = choices[0].get("message", {}).get("content")
                usage_metadata = data.get("usage")
                response_model = str(data.get("model") or model)
            else:
                response = await _chat_model(base_url, api_key, model).ainvoke(messages)
                content = _extract_text(response.content)
                usage_metadata = getattr(response, "usage_metadata", None)
                response_metadata = getattr(response, "response_metadata", None)
                response_model = str(_metadata_value(response_metadata, "model_name", "model") or model)
            if isinstance(content, str) and content.strip():
                latency_ms = int((time.perf_counter() - started) * 1000)
                usage = _provider_usage(usage_metadata, response_model, latency_ms)
                if usage is None:
                    usage = estimate_usage(response_model, messages, content.strip(), latency_ms)
                return content.strip(), usage
            # 空正文视为失败请求，即使携带 usage 也不计入最终结果。
        except Exception as exc:
            logger.warning("LLM once provider %s (%s) failed: %s", name, model, exc)
    return None, unavailable_usage(last_model)


async def chat_completion_once(
    prompt: str,
    system_prompt: str = ORGANIZE_SYSTEM_PROMPT,
) -> str | None:
    """兼容原非流式调用方；需要 usage 时使用 chat_completion_with_usage。"""
    content, _ = await chat_completion_with_usage(prompt, system_prompt)
    return content
