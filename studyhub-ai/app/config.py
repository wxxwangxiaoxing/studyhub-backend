from pathlib import Path
from typing import Literal

from pydantic import AliasChoices, Field, field_validator
from pydantic_settings import BaseSettings

from app.constants import (
    DEFAULT_EMBEDDING_MODEL,
    DEFAULT_EMBEDDING_VECTOR_SIZE,
    DEFAULT_FALLBACK_BASE_URL,
    DEFAULT_FALLBACK_MODEL,
    DEFAULT_LLM_HISTORY_LIMIT,
    DEFAULT_LLM_HISTORY_TEXT_MAX_CHARS,
    DEFAULT_LLM_TIMEOUT_SECONDS,
    DEFAULT_OPENAI_BASE_URL,
    DEFAULT_OPENAI_MODEL,
    DEFAULT_ORGANIZE_PROMPT_MAX_CHARS,
    DEFAULT_QDRANT_COLLECTION,
    DEFAULT_QDRANT_URL,
    DEFAULT_RAG_CHUNK_MAX_CHARS,
    DEFAULT_RAG_CHUNK_OVERLAP_CHARS,
    DEFAULT_RAG_DENSE_THRESHOLD,
    DEFAULT_RAG_RETRIEVAL_WINDOW_MAX,
    DEFAULT_RAG_RETRIEVAL_WINDOW_MULTIPLIER,
    DEFAULT_RAG_RETRIEVAL_WINDOW_OFFSET,
    DEFAULT_RAG_SNIPPET_MAX_CHARS,
    DEFAULT_RAG_UPSERT_BATCH_SIZE,
)

_ENV_FILE = Path(__file__).resolve().parents[1] / ".env"


class Settings(BaseSettings):
    app_name: str = "studyhub-ai"
    host: str = "0.0.0.0"
    port: int = 8001
    internal_token: str = Field(repr=False)
    qdrant_url: str = DEFAULT_QDRANT_URL
    qdrant_path: str = ""
    qdrant_api_key: str = Field(default="", repr=False)
    qdrant_collection: str = DEFAULT_QDRANT_COLLECTION
    rag_db_path: str = ""
    embedding_cache_dir: str = "data/embeddings"
    embedding_model: str = DEFAULT_EMBEDDING_MODEL
    embedding_vector_size: int = Field(default=DEFAULT_EMBEDDING_VECTOR_SIZE, gt=0)
    rag_dense_threshold: float = DEFAULT_RAG_DENSE_THRESHOLD
    rag_chunk_max_chars: int = Field(default=DEFAULT_RAG_CHUNK_MAX_CHARS, gt=0)
    rag_chunk_overlap_chars: int = Field(default=DEFAULT_RAG_CHUNK_OVERLAP_CHARS, ge=0)
    rag_retrieval_window_multiplier: int = Field(default=DEFAULT_RAG_RETRIEVAL_WINDOW_MULTIPLIER, ge=1)
    rag_retrieval_window_offset: int = Field(default=DEFAULT_RAG_RETRIEVAL_WINDOW_OFFSET, ge=0)
    rag_retrieval_window_max: int = Field(default=DEFAULT_RAG_RETRIEVAL_WINDOW_MAX, gt=0)
    rag_snippet_max_chars: int = Field(default=DEFAULT_RAG_SNIPPET_MAX_CHARS, gt=0)
    rag_upsert_batch_size: int = Field(default=DEFAULT_RAG_UPSERT_BATCH_SIZE, gt=0)
    openai_api_key: str = Field(default="", repr=False)
    openai_base_url: str = DEFAULT_OPENAI_BASE_URL
    openai_model: str = DEFAULT_OPENAI_MODEL
    fallback_api_key: str = Field(default="", repr=False)
    fallback_base_url: str = DEFAULT_FALLBACK_BASE_URL
    fallback_model: str = DEFAULT_FALLBACK_MODEL
    llm_timeout_seconds: float = Field(default=DEFAULT_LLM_TIMEOUT_SECONDS, gt=0)
    llm_history_limit: int = Field(default=DEFAULT_LLM_HISTORY_LIMIT, ge=1)
    llm_history_text_max_chars: int = Field(default=DEFAULT_LLM_HISTORY_TEXT_MAX_CHARS, gt=0)
    organize_prompt_max_chars: int = Field(default=DEFAULT_ORGANIZE_PROMPT_MAX_CHARS, gt=0)
    ai_llm_backend: Literal["legacy", "langchain"] = Field(
        default="langchain",
        validation_alias=AliasChoices("STUDYHUB_AI_LLM_BACKEND", "STUDYHUB_AI_AI_LLM_BACKEND"),
    )
    ai_orchestrator: Literal["legacy", "graph"] = Field(
        default="graph",
        validation_alias=AliasChoices("STUDYHUB_AI_ORCHESTRATOR", "STUDYHUB_AI_AI_ORCHESTRATOR"),
    )

    model_config = {"env_prefix": "STUDYHUB_AI_", "env_file": str(_ENV_FILE), "extra": "ignore", "populate_by_name": True}

    @field_validator("internal_token")
    @classmethod
    def validate_internal_token(cls, value: str) -> str:
        token = value.strip()
        if len(token) < 32:
            raise ValueError("STUDYHUB_AI_INTERNAL_TOKEN 长度至少为 32 个字符")
        lowered = token.lower()
        weak_markers = ("change-me", "change_me", "replace-with", "replace_with", "your-token", "example")
        if any(marker in lowered for marker in weak_markers):
            raise ValueError("STUDYHUB_AI_INTERNAL_TOKEN 不能使用示例或弱默认值")
        return token


settings = Settings()
