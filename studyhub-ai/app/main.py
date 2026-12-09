import asyncio
import base64
import binascii
import secrets
from typing import Annotated, AsyncIterator, List, Literal

from fastapi import APIRouter, Depends, FastAPI, HTTPException, Security, status
from fastapi.responses import StreamingResponse
from fastapi.security import APIKeyHeader
from pydantic import BaseModel, Field, model_validator

from app.config import settings
from app.constants import (
    SUMMARY_DEFAULT_MAX_CHARS,
    SUMMARY_MAX_COMMENT_CHARS,
    SUMMARY_MAX_COMMENTS_PER_ITEM,
    SUMMARY_MAX_DOCUMENT_CONTENT_CHARS,
    SUMMARY_MAX_INPUT_CHARS,
    SUMMARY_MAX_ITEMS,
    SUMMARY_MAX_ITEM_CONTENT_CHARS,
    SUMMARY_MAX_OUTPUT_CHARS,
    SUMMARY_MAX_TITLE_CHARS,
)
from app.observability import RequestIdMiddleware, configure_logging
from app.prompts import (
    SPEED_READ_SYSTEM_PROMPT,
    build_chat_prompt,
    build_reference_context,
    build_speed_read_prompt,
)
from app.services.doc_parser import organize_markdown_draft_with_llm
from app.services.hot_news_crawler import collect_hot_news
from app.services.llm_client import stream_chat_completion
from app.services.rag_store import rag_store
from app.services.sse import sse_event
from app.services.workflows.chat_graph import stream_chat_events_graph
from app.services.workflows.organize_graph import organize_document_graph
from app.services.workflows.rag_search_graph import search_rag_graph
from app.services.workflows.speed_read_graph import stream_speed_read_events_graph
from app.services.workflows.summary_graph import summarize_target_graph

configure_logging()
app = FastAPI(title="StudyHub AI Worker", version="0.1.0")
app.add_middleware(RequestIdMiddleware)

MAX_UPLOAD_BYTES = 5 * 1024 * 1024
MAX_BASE64_LENGTH = 4 * ((MAX_UPLOAD_BYTES + 2) // 3)
UNPROCESSABLE_STATUS = getattr(status, "HTTP_422_UNPROCESSABLE_CONTENT", 422)

internal_api_key_header = APIKeyHeader(name="X-Internal-Token", auto_error=False)


def require_internal_token(api_key: str | None = Security(internal_api_key_header)) -> str:
    expected = settings.internal_token
    if not expected or not api_key or not secrets.compare_digest(api_key, expected):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="无效的内部服务令牌",
        )
    return api_key


internal_router = APIRouter(prefix="/internal/ai", dependencies=[Depends(require_internal_token)])


class RagHit(BaseModel):
    docId: str = Field(max_length=128)
    revision: int = Field(ge=1)
    title: str = Field(max_length=300)
    category: str = Field(default="", max_length=100)
    section: str = Field(default="", max_length=300)
    snippet: str = Field(default="", max_length=2000)
    score: float


class ChatStreamRequest(BaseModel):
    message: str = Field(min_length=1, max_length=4000)
    scope: str = Field(default="ALL", max_length=32)
    history: List[dict] = Field(default_factory=list, max_length=50)
    citations: List[RagHit] = Field(default_factory=list, max_length=12)


class SpeedReadRequest(BaseModel):
    newsId: str = Field(max_length=128)
    title: str = Field(max_length=300)
    url: str = Field(default="", max_length=2048)


class SyncDocRequest(BaseModel):
    documentId: str = Field(max_length=128)
    revision: int = Field(ge=1)
    published: bool
    title: str = Field(default="", max_length=300)
    category: str = Field(default="", max_length=100)
    content: str = Field(default="", max_length=5_000_000)


class RagSearchRequest(BaseModel):
    query: str = Field(min_length=1, max_length=4000)
    docId: str | None = Field(default=None, max_length=128)
    category: str | None = Field(default=None, max_length=100)
    limit: int = Field(default=10, ge=1, le=100)


class HotNewsSourceRequest(BaseModel):
    sourceKey: str = Field(pattern=r"^[A-Za-z0-9_-]{1,64}$")
    sourceLabel: str = Field(default="", max_length=100)
    sourceType: str = Field(pattern=r"^(HTML|JSON_API|RSS)$")
    sourceUrl: str = Field(min_length=1, max_length=500)
    maxItems: int = Field(default=20, ge=1, le=50)


class HotNewsCollectRequest(BaseModel):
    sources: List[HotNewsSourceRequest] = Field(min_length=1, max_length=10)
    blockedKeywords: List[str] = Field(default_factory=list, max_length=100)
    llmLimit: int = Field(default=0, ge=0, le=50)


class OrganizeDocRequest(BaseModel):
    filename: str = Field(default="untitled.md", max_length=255)
    contentBase64: str = Field(max_length=MAX_BASE64_LENGTH)
    allowedCategories: List[str] = Field(min_length=1, max_length=50)
    defaultCategory: str = Field(min_length=1, max_length=100)

    @model_validator(mode="after")
    def validate_categories(self):
        categories = [item.strip() for item in self.allowedCategories if item.strip()]
        if len(categories) != len(set(categories)):
            raise ValueError("allowedCategories 不能包含重复分类")
        if self.defaultCategory.strip() not in categories:
            raise ValueError("defaultCategory 必须属于 allowedCategories")
        self.allowedCategories = categories
        self.defaultCategory = self.defaultCategory.strip()
        return self


SummaryComment = Annotated[str, Field(max_length=SUMMARY_MAX_COMMENT_CHARS)]


class SummaryItemRequest(BaseModel):
    title: str = Field(default="", max_length=SUMMARY_MAX_TITLE_CHARS)
    content: str = Field(default="", max_length=SUMMARY_MAX_ITEM_CONTENT_CHARS)
    comments: List[SummaryComment] = Field(default_factory=list, max_length=SUMMARY_MAX_COMMENTS_PER_ITEM)


class SummarizeRequest(BaseModel):
    targetType: Literal["DOCUMENT", "CIRCLE"]
    title: str = Field(default="", max_length=SUMMARY_MAX_TITLE_CHARS)
    content: str = Field(default="", max_length=SUMMARY_MAX_DOCUMENT_CONTENT_CHARS)
    items: List[SummaryItemRequest] = Field(default_factory=list, max_length=SUMMARY_MAX_ITEMS)
    maxChars: int = Field(default=SUMMARY_DEFAULT_MAX_CHARS, ge=1, le=SUMMARY_MAX_OUTPUT_CHARS)

    @model_validator(mode="after")
    def validate_target_input(self):
        if self.targetType == "DOCUMENT" and not self.content.strip():
            raise ValueError("DOCUMENT 摘要内容不能为空")
        input_chars = len(self.title) + len(self.content)
        input_chars += sum(
            len(item.title) + len(item.content) + sum(len(comment) for comment in item.comments)
            for item in self.items
        )
        if input_chars > SUMMARY_MAX_INPUT_CHARS:
            raise ValueError(f"摘要输入总长度不能超过 {SUMMARY_MAX_INPUT_CHARS} 个字符")
        return self


def _decode_organize_content(content_base64: str) -> bytes:
    try:
        raw_bytes = base64.b64decode(content_base64, validate=True)
    except (binascii.Error, ValueError) as exc:
        raise HTTPException(
            status_code=UNPROCESSABLE_STATUS,
            detail="contentBase64 不是合法的 Base64 内容",
        ) from exc
    if len(raw_bytes) > MAX_UPLOAD_BYTES:
        raise HTTPException(
            status_code=UNPROCESSABLE_STATUS,
            detail=f"上传文件不能超过 {MAX_UPLOAD_BYTES} 字节",
        )
    return raw_bytes


@app.get("/health")
async def health() -> dict:
    return {"status": "UP"}


async def _encode_graph_events(events) -> AsyncIterator[str]:
    async for event in events:
        yield sse_event(event.name, event.data)


@internal_router.get("/rag/stats")
async def rag_stats() -> dict:
    return await asyncio.to_thread(rag_store.stats)


@internal_router.post("/rag/sync")
def sync_document(req: SyncDocRequest) -> dict:
    revision, count = rag_store.sync(req.documentId, req.revision, req.published, req.title, req.category, req.content)
    return {"documentId": req.documentId, "revision": revision, "chunks": count}


@internal_router.post("/rag/search")
async def search_rag(req: RagSearchRequest) -> list[RagHit]:
    if settings.ai_orchestrator == "graph":
        return await search_rag_graph(req.query, req.limit, req.docId, req.category, store=rag_store)
    return await asyncio.to_thread(rag_store.search, req.query, req.limit, req.docId, req.category)


@internal_router.post("/chat/stream")
async def chat_stream(req: ChatStreamRequest) -> StreamingResponse:
    citations = [hit.model_dump() for hit in req.citations]

    context_text = build_reference_context(citations)
    prompt = build_chat_prompt(req.message, context_text)
    events = (
        stream_chat_events_graph(prompt, citations=citations, history=req.history)
        if settings.ai_orchestrator == "graph"
        else stream_chat_completion(prompt, citations=citations, history=req.history)
    )
    body = (
        _encode_graph_events(events)
        if settings.ai_orchestrator == "graph"
        else events
    )
    return StreamingResponse(body, media_type="text/event-stream")


@internal_router.post("/speed-read/stream")
async def speed_read_stream(req: SpeedReadRequest) -> StreamingResponse:
    prompt = build_speed_read_prompt(req.title, req.url)
    if settings.ai_orchestrator == "graph":
        return StreamingResponse(
            _encode_graph_events(stream_speed_read_events_graph(req.title, req.url)),
            media_type="text/event-stream",
        )
    return StreamingResponse(
        stream_chat_completion(prompt, system_prompt=SPEED_READ_SYSTEM_PROMPT),
        media_type="text/event-stream",
    )


@internal_router.post("/hot-news/collect")
async def collect_external_hot_news(req: HotNewsCollectRequest) -> dict:
    result = await collect_hot_news(
        [source.model_dump() for source in req.sources],
        req.blockedKeywords,
        req.llmLimit,
    )
    return {"items": result.items, "errors": result.errors, "usage": result.usage}


@internal_router.post("/organize-document")
async def organize_document(req: OrganizeDocRequest) -> dict:
    raw_bytes = await asyncio.to_thread(_decode_organize_content, req.contentBase64)
    if settings.ai_orchestrator == "graph":
        return await organize_document_graph(
            req.filename,
            raw_bytes,
            req.allowedCategories,
            req.defaultCategory,
        )
    return await organize_markdown_draft_with_llm(
        req.filename,
        raw_bytes,
        req.allowedCategories,
        req.defaultCategory,
    )


@internal_router.post("/summarize")
async def summarize_target(req: SummarizeRequest) -> dict:
    return await summarize_target_graph(
        req.targetType,
        title=req.title,
        content=req.content,
        items=[item.model_dump() for item in req.items],
        max_chars=req.maxChars,
    )


app.include_router(internal_router)
