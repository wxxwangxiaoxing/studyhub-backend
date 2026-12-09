"""文档/圈子摘要图：限制不可信输入、调用主备 LLM，并保留明确来源的 usage。"""

import re
from typing import Any, TypedDict

from langgraph.graph import END, START, StateGraph

from app.constants import (
    SUMMARY_DEFAULT_MAX_CHARS,
    SUMMARY_MAX_COMMENT_CHARS,
    SUMMARY_MAX_COMMENTS_PER_ITEM,
    SUMMARY_MAX_DOCUMENT_CONTENT_CHARS,
    SUMMARY_MAX_INPUT_CHARS,
    SUMMARY_MAX_ITEM_CONTENT_CHARS,
    SUMMARY_MAX_ITEMS,
    SUMMARY_MAX_OUTPUT_CHARS,
    SUMMARY_MAX_TITLE_CHARS,
)
from app.prompts import SUMMARY_SYSTEM_PROMPT, build_summary_prompt
from app.services.llm_client import chat_completion_with_usage, local_usage


class SummaryState(TypedDict, total=False):
    target_type: str
    title: str
    content: str
    items: list[dict]
    max_chars: int
    payload: dict
    result: dict


def _take_text(value: Any, limit: int, remaining: int) -> str:
    text = value if isinstance(value, str) else str(value or "")
    return text[:max(0, min(limit, remaining))]


def _bounded_payload(target_type: str, title: str, content: str, items: list[dict]) -> dict:
    """即使调用方绕过 HTTP 校验，也确保进入提示词的数据字符数有上限。"""
    remaining = SUMMARY_MAX_INPUT_CHARS
    bounded_title = _take_text(title, SUMMARY_MAX_TITLE_CHARS, remaining)
    remaining -= len(bounded_title)
    if target_type == "DOCUMENT":
        bounded_content = _take_text(
            content,
            SUMMARY_MAX_DOCUMENT_CONTENT_CHARS,
            remaining,
        )
        return {"title": bounded_title, "content": bounded_content}

    bounded_items: list[dict] = []
    for raw_item in items[:SUMMARY_MAX_ITEMS]:
        if remaining <= 0:
            break
        item = raw_item if isinstance(raw_item, dict) else {}
        item_title = _take_text(item.get("title"), SUMMARY_MAX_TITLE_CHARS, remaining)
        remaining -= len(item_title)
        item_content = _take_text(item.get("content"), SUMMARY_MAX_ITEM_CONTENT_CHARS, remaining)
        remaining -= len(item_content)
        raw_comments = item.get("comments") or []
        if isinstance(raw_comments, str):
            raw_comments = [raw_comments]
        comments: list[str] = []
        for raw_comment in raw_comments[:SUMMARY_MAX_COMMENTS_PER_ITEM]:
            if remaining <= 0:
                break
            comment = _take_text(raw_comment, SUMMARY_MAX_COMMENT_CHARS, remaining)
            remaining -= len(comment)
            comments.append(comment)
        bounded_items.append({"title": item_title, "content": item_content, "comments": comments})
    return {"title": bounded_title, "items": bounded_items}


def _local_summary(target_type: str, payload: dict, max_chars: int) -> str:
    """模型不可用时的确定性本地降级，不产生 Token 消耗。"""
    title = payload.get("title", "").strip() or ("圈子讨论摘要" if target_type == "CIRCLE" else "文档摘要")
    if target_type == "DOCUMENT":
        content = re.sub(r"\s+", " ", payload.get("content", "")).strip()
        summary = f"# {title}\n\n{content}" if content else f"# {title}"
        return summary[:max_chars]

    lines = [f"# {title}", ""]
    for item in payload.get("items", []):
        label = item.get("title", "").strip() or "讨论话题"
        content = re.sub(r"\s+", " ", item.get("content", "")).strip()
        line = f"- **{label}**"
        if content:
            line += f"：{content}"
        comments = item.get("comments") or []
        if comments:
            first_comment = re.sub(r"\s+", " ", comments[0]).strip()
            line += f"（评论：{first_comment}）"
        lines.append(line)
    return "\n".join(lines)[:max_chars]


async def prepare_node(state: SummaryState) -> dict:
    target_type = state["target_type"]
    return {
        "payload": _bounded_payload(
            target_type,
            state.get("title", ""),
            state.get("content", ""),
            state.get("items") or [],
        )
    }


async def summarize_node(state: SummaryState) -> dict:
    target_type = state["target_type"]
    payload = state["payload"]
    max_chars = state["max_chars"]
    prompt = build_summary_prompt(target_type, payload, max_chars)
    reply, usage = await chat_completion_with_usage(prompt, SUMMARY_SYSTEM_PROMPT)
    if isinstance(reply, str) and reply.strip():
        summary_md = reply.strip()[:max_chars]
    else:
        summary_md = _local_summary(target_type, payload, max_chars)
        usage = local_usage()
    return {"result": {"summaryMd": summary_md, "usage": usage}}


def build_summary_graph():
    builder = StateGraph(SummaryState)
    builder.add_node("prepare", prepare_node)
    builder.add_node("summarize", summarize_node)
    builder.add_edge(START, "prepare")
    builder.add_edge("prepare", "summarize")
    builder.add_edge("summarize", END)
    return builder.compile()


summary_graph = build_summary_graph()


async def summarize_target_graph(
    target_type: str,
    title: str = "",
    content: str = "",
    items: list[dict] | None = None,
    max_chars: int = SUMMARY_DEFAULT_MAX_CHARS,
) -> dict:
    if target_type not in {"DOCUMENT", "CIRCLE"}:
        raise ValueError("targetType 仅支持 DOCUMENT 或 CIRCLE")
    try:
        bounded_max_chars = max(1, min(SUMMARY_MAX_OUTPUT_CHARS, int(max_chars)))
    except (TypeError, ValueError) as exc:
        raise ValueError("maxChars 必须是整数") from exc
    result = await summary_graph.ainvoke({
        "target_type": target_type,
        "title": title,
        "content": content,
        "items": items or [],
        "max_chars": bounded_max_chars,
    })
    return result["result"]
