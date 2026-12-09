import asyncio
from functools import lru_cache
import io
import json
import logging
from pathlib import Path
import re

from app.config import settings
from app.constants import (
    DEFAULT_ORGANIZE_TAGS,
    ORGANIZE_FIELD_CATEGORY,
    ORGANIZE_FIELD_CONTENT,
    ORGANIZE_FIELD_SUMMARY,
    ORGANIZE_FIELD_TAGS,
    ORGANIZE_FIELD_TITLE,
)
from app.prompts import build_organize_prompt as render_organize_prompt
from app.services.llm_client import chat_completion_with_usage, local_usage

logger = logging.getLogger(__name__)
MAX_PARSED_TEXT_CHARS = 200_000
_CATEGORY_RULES_PATH = Path(__file__).resolve().parents[1] / "category_rules.json"


@lru_cache(maxsize=1)
def _load_category_rules() -> dict[str, list[str]]:
    try:
        return json.loads(_CATEGORY_RULES_PATH.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        logger.exception("加载文档分类规则失败：%s", _CATEGORY_RULES_PATH)
        return {}


def extract_text_from_upload(filename: str, raw_bytes: bytes) -> str:
    lower = filename.lower()
    if lower.endswith(".pdf"):
        try:
            from pypdf import PdfReader

            reader = PdfReader(io.BytesIO(raw_bytes))
            pages = [page.extract_text() or "" for page in reader.pages]
            text = "\n".join(pages).strip()
            if text:
                return text[:MAX_PARSED_TEXT_CHARS]
        except Exception:
            logger.exception("PDF 文本提取失败：%s", filename)
    return raw_bytes.decode("utf-8", errors="ignore").strip()[:MAX_PARSED_TEXT_CHARS]


def _organize_from_text(
    filename: str,
    raw_text: str,
    allowed_categories: list[str],
    default_category: str,
) -> dict:
    lines = [ln.strip() for ln in raw_text.splitlines() if ln.strip()]

    suggested_title = filename.rsplit(".", 1)[0][:120]
    for ln in lines[:5]:
        cleaned = re.sub(r"^#+\s*", "", ln)
        if len(cleaned) >= 4:
            suggested_title = cleaned[:120]
            break

    plain = re.sub(r"[#*`>_~\-]+", " ", raw_text)
    plain = re.sub(r"\s+", " ", plain).strip()
    suggested_summary = plain[:140] if plain else f"基于 {filename} 自动整理的学习笔记。"

    lower_all = (filename + " " + raw_text[:500]).lower()
    rules = _load_category_rules()
    category = default_category
    for candidate in allowed_categories:
        keywords = rules.get(candidate, [])
        if any(keyword.lower() in lower_all for keyword in keywords):
            category = candidate
            break

    content_md = raw_text if raw_text.startswith("#") else f"# {suggested_title}\n\n## 核心内容提炼\n\n{raw_text}"
    return {
        ORGANIZE_FIELD_TITLE: suggested_title,
        ORGANIZE_FIELD_SUMMARY: suggested_summary,
        ORGANIZE_FIELD_CATEGORY: category,
        ORGANIZE_FIELD_TAGS: [category, *DEFAULT_ORGANIZE_TAGS],
        ORGANIZE_FIELD_CONTENT: content_md[:50000],
    }


def _parse_and_build_fallback(
    filename: str,
    raw_bytes: bytes,
    allowed_categories: list[str],
    default_category: str,
) -> tuple[dict, str]:
    raw_text = extract_text_from_upload(filename, raw_bytes)
    return _organize_from_text(filename, raw_text, allowed_categories, default_category), raw_text


def organize_markdown_draft(
    filename: str,
    raw_bytes: bytes,
    allowed_categories: list[str],
    default_category: str,
) -> dict:
    fallback, _ = _parse_and_build_fallback(filename, raw_bytes, allowed_categories, default_category)
    return fallback


def build_organize_prompt(filename: str, raw_text: str, allowed_categories: list[str]) -> str:
    return render_organize_prompt(
        filename,
        raw_text,
        allowed_categories,
        max_chars=settings.organize_prompt_max_chars,
    )


def validate_organize_reply(
    reply: str | None,
    fallback: dict,
    allowed_categories: list[str],
) -> dict:
    """校验并规范化 LLM JSON；失败时始终退回规则整理结果。"""
    if not reply:
        return fallback

    cleaned = re.sub(r"^```(?:json)?\s*|\s*```$", "", reply.strip(), flags=re.IGNORECASE | re.DOTALL)
    try:
        parsed = json.loads(cleaned)
        if not isinstance(parsed, dict):
            return fallback
        category = str(parsed.get(ORGANIZE_FIELD_CATEGORY) or "").strip()
        if category not in allowed_categories:
            category = fallback[ORGANIZE_FIELD_CATEGORY]
        tags = parsed.get(ORGANIZE_FIELD_TAGS)
        if not isinstance(tags, list) or not tags:
            tags = fallback[ORGANIZE_FIELD_TAGS]
        return {
            ORGANIZE_FIELD_TITLE: str(parsed.get(ORGANIZE_FIELD_TITLE) or fallback[ORGANIZE_FIELD_TITLE])[:120],
            ORGANIZE_FIELD_SUMMARY: str(parsed.get(ORGANIZE_FIELD_SUMMARY) or fallback[ORGANIZE_FIELD_SUMMARY])[:200],
            ORGANIZE_FIELD_CATEGORY: category,
            ORGANIZE_FIELD_TAGS: [str(t)[:24] for t in tags[:5]],
            ORGANIZE_FIELD_CONTENT: str(parsed.get(ORGANIZE_FIELD_CONTENT) or fallback[ORGANIZE_FIELD_CONTENT])[:50000],
        }
    except (json.JSONDecodeError, TypeError, ValueError):
        return fallback


async def organize_markdown_draft_with_llm(
    filename: str,
    raw_bytes: bytes,
    allowed_categories: list[str],
    default_category: str,
) -> dict:
    fallback, raw_text = await asyncio.to_thread(
        _parse_and_build_fallback,
        filename,
        raw_bytes,
        allowed_categories,
        default_category,
    )
    if not raw_text:
        return {**fallback, "usage": local_usage()}

    prompt = build_organize_prompt(filename, raw_text, allowed_categories)
    reply, usage = await chat_completion_with_usage(prompt)
    result = validate_organize_reply(reply, fallback, allowed_categories)
    return {**result, "usage": usage if reply is not None else local_usage()}
