from contextlib import closing
from hashlib import blake2b
import logging
import math
from pathlib import Path
import re
import sqlite3
import threading
from typing import Dict, List, Optional
from uuid import NAMESPACE_URL, uuid5

from qdrant_client import QdrantClient, models

from app.config import settings
from app.constants import (
    DEFAULT_RAG_CHUNK_MAX_CHARS,
    DEFAULT_RAG_CHUNK_OVERLAP_CHARS,
    PAYLOAD_CATEGORY,
    PAYLOAD_DOC_ID,
    PAYLOAD_REVISION,
    PAYLOAD_SECTION,
    PAYLOAD_SNIPPET,
    PAYLOAD_TITLE,
    QDRANT_VECTOR_DENSE,
    QDRANT_VECTOR_TERMS,
)

logger = logging.getLogger(__name__)


def _tokenize(text: str, query: bool = False) -> Dict[str, int]:
    parts = re.findall(r"[a-z0-9]+(?:[._+#-][a-z0-9]+|[+#]+)*|[\u3400-\u9fff]+", text.lower())
    freq: Dict[str, int] = {}
    for p in parts:
        if "\u3400" <= p[0] <= "\u9fff":
            bigrams = [p[index:index + 2] for index in range(len(p) - 1)]
            terms = bigrams if query and bigrams else [*p, *bigrams]
        else:
            terms = [p, *(token for token in re.split(r"[._+#-]+", p) if token and token != p)]
        for term in terms:
            freq[term] = freq.get(term, 0) + 1
    return freq


def _sparse(text: str, query: bool = False) -> models.SparseVector:
    weights: Dict[int, float] = {}
    for term, frequency in _tokenize(text, query=query).items():
        index = int.from_bytes(blake2b(term.encode("utf-8"), digest_size=4).digest(), "big")
        weight = math.log1p(frequency) * (0.35 if len(term) == 1 else 1.0)
        weights[index] = weights.get(index, 0.0) + weight
    return models.SparseVector(indices=list(weights), values=list(weights.values()))


def chunk_markdown(
    title: str,
    content: str,
    max_chars: int = DEFAULT_RAG_CHUNK_MAX_CHARS,
    overlap: int = DEFAULT_RAG_CHUNK_OVERLAP_CHARS,
) -> List[tuple[str, str]]:
    """Split Markdown by headings while keeping fenced code blocks intact."""
    lines = (content or "").splitlines()
    sections: List[tuple[str, List[str]]] = []
    headings: List[str] = []
    buf: List[str] = []
    in_code = False

    def current_breadcrumb() -> str:
        return " > ".join([title] + headings) if headings else title

    for line in lines:
        stripped = line.strip()
        if stripped.startswith("```"):
            in_code = not in_code
            buf.append(line)
            continue
        if not in_code:
            m = re.match(r"^(#{1,3})\s+(.+)$", stripped)
            if m:
                if buf and "\n".join(buf).strip():
                    sections.append((current_breadcrumb(), buf))
                    buf = []
                level = len(m.group(1))
                heading_text = m.group(2).strip()
                headings = headings[: level - 1]
                headings.append(heading_text)
                continue
        buf.append(line)

    if buf and "\n".join(buf).strip():
        sections.append((current_breadcrumb(), buf))

    if not sections:
        return [(title, (content or title).strip())]

    chunks: List[tuple[str, str]] = []
    for breadcrumb, sec_lines in sections:
        text = "\n".join(sec_lines).strip()
        if len(text) <= max_chars:
            chunks.append((breadcrumb, text))
            continue
        start = 0
        while start < len(text):
            end = min(len(text), start + max_chars)
            chunks.append((breadcrumb, text[start:end].strip()))
            if end >= len(text):
                break
            start = max(start + 1, end - overlap)
    return chunks


def _retrieval_window_size(top_k: int) -> int:
    return min(
        settings.rag_retrieval_window_multiplier * top_k + settings.rag_retrieval_window_offset,
        settings.rag_retrieval_window_max,
    )


class PersistentHybridRagStore:
    """Qdrant 持久化索引与 SQLite 版本记录。"""

    def __init__(self, db_path: Optional[str] = None, client=None, embedder=None) -> None:
        default_path = Path(__file__).resolve().parents[2] / "data" / "rag_index.db"
        self._db_path = Path(db_path or settings.rag_db_path or default_path)
        self._db_path.parent.mkdir(parents=True, exist_ok=True)
        self._client = client
        self._embedder = embedder
        self._ready_lock = threading.Lock()
        self._document_locks = [threading.Lock() for _ in range(64)]
        self._ready = False
        self._collection = settings.qdrant_collection
        with closing(self._connect()) as conn, conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS rag_index_revisions (
                    doc_id TEXT PRIMARY KEY,
                    revision INTEGER NOT NULL,
                    chunk_count INTEGER NOT NULL
                )
                """
            )

    def _connect(self) -> sqlite3.Connection:
        return sqlite3.connect(str(self._db_path), timeout=60)

    def _ensure_collection(self):
        with self._ready_lock:
            if self._ready:
                return self._client
            if self._client is None:
                if settings.qdrant_path:
                    self._client = QdrantClient(path=settings.qdrant_path)
                else:
                    self._client = QdrantClient(url=settings.qdrant_url,
                                                api_key=settings.qdrant_api_key or None, timeout=10)
            if not self._client.collection_exists(self._collection):
                try:
                    self._client.create_collection(
                        self._collection,
                        vectors_config={
                            QDRANT_VECTOR_DENSE: models.VectorParams(
                                size=settings.embedding_vector_size,
                                distance=models.Distance.COSINE,
                            )
                        },
                        sparse_vectors_config={
                            QDRANT_VECTOR_TERMS: models.SparseVectorParams(modifier=models.Modifier.IDF)
                        },
                    )
                except Exception:
                    if not self._client.collection_exists(self._collection):
                        raise
            self._ready = True
            return self._client

    def _embedding_model(self):
        with self._ready_lock:
            if self._embedder is None:
                from fastembed import TextEmbedding

                self._embedder = TextEmbedding(
                    model_name=settings.embedding_model,
                    cache_dir=settings.embedding_cache_dir,
                )
            return self._embedder

    def _document_filter(self, doc_id: str, revision: Optional[models.Range] = None) -> models.Filter:
        conditions = [models.FieldCondition(key=PAYLOAD_DOC_ID, match=models.MatchValue(value=doc_id))]
        if revision is not None:
            conditions.append(models.FieldCondition(key=PAYLOAD_REVISION, range=revision))
        return models.Filter(must=conditions)

    def _read_revision(self, doc_id: str) -> Optional[tuple[int, int]]:
        with closing(self._connect()) as conn:
            return conn.execute(
                "SELECT revision, chunk_count FROM rag_index_revisions WHERE doc_id = ?", (doc_id,)
            ).fetchone()

    def _lock_for_document(self, doc_id: str) -> threading.Lock:
        return self._document_locks[hash(doc_id) % len(self._document_locks)]

    def _build_points(self, doc_id: str, revision: int, title: str,
                      category: str, content: str) -> list[models.PointStruct]:
        chunks = chunk_markdown(
            title,
            content or title,
            max_chars=settings.rag_chunk_max_chars,
            overlap=settings.rag_chunk_overlap_chars,
        )
        passages = [f"{section}\n{text}" for section, text in chunks]
        vectors = self._embedding_model().passage_embed(passages)
        points = []
        for index, ((section, text), passage, vector) in enumerate(zip(chunks, passages, vectors, strict=True)):
            values = {QDRANT_VECTOR_DENSE: [float(component) for component in vector]}
            terms = _sparse(passage)
            if terms.indices:
                values[QDRANT_VECTOR_TERMS] = terms
            points.append(models.PointStruct(
                id=str(uuid5(NAMESPACE_URL, f"studyhub:{doc_id}:{revision}:{index}")),
                vector=values,
                payload={
                    PAYLOAD_DOC_ID: doc_id,
                    PAYLOAD_REVISION: revision,
                    PAYLOAD_TITLE: title,
                    PAYLOAD_CATEGORY: category,
                    PAYLOAD_SECTION: section,
                    PAYLOAD_SNIPPET: text[:settings.rag_snippet_max_chars],
                },
            ))
        return points

    def _persist_revision(self, doc_id: str, revision: int,
                          chunk_count: int) -> tuple[int, int, bool]:
        with closing(self._connect()) as conn, conn:
            conn.execute("BEGIN IMMEDIATE")
            prior = conn.execute(
                "SELECT revision, chunk_count FROM rag_index_revisions WHERE doc_id = ?", (doc_id,)
            ).fetchone()
            if prior and prior[0] >= revision:
                return prior[0], prior[1], False
            conn.execute(
                """
                INSERT INTO rag_index_revisions (doc_id, revision, chunk_count) VALUES (?, ?, ?)
                ON CONFLICT(doc_id) DO UPDATE SET revision = excluded.revision,
                                                  chunk_count = excluded.chunk_count
                """,
                (doc_id, revision, chunk_count),
            )
        return revision, chunk_count, True

    def _compensate_new_chunks(self, client, doc_id: str, revision: int) -> None:
        try:
            client.delete(
                self._collection,
                self._document_filter(doc_id, models.Range(gte=revision, lte=revision)),
                wait=True,
            )
        except Exception:
            logger.exception("清理文档 %s revision=%s 的补偿分块失败", doc_id, revision)

    def sync(self, doc_id: str, revision: int, published: bool, title: str = "",
             category: str = "", content: str = "") -> tuple[int, int]:
        # 先以只读连接拦截旧版本重放，避免无意义地进入写锁、加载模型或访问 Qdrant。
        prior = self._read_revision(doc_id)
        if prior and prior[0] >= revision:
            return prior[0], prior[1]

        with self._lock_for_document(doc_id):
            prior = self._read_revision(doc_id)
            if prior and prior[0] >= revision:
                return prior[0], prior[1]

            client = self._ensure_collection()
            points = self._build_points(doc_id, revision, title, category, content) if published else []
            new_write_attempted = False
            try:
                # 先删除旧分块再写新分块，搜索窗口不会同时被新旧 revision 占据。
                obsolete = models.Range(lt=revision) if published else models.Range(lte=revision)
                client.delete(self._collection, self._document_filter(doc_id, obsolete), wait=True)
                if points:
                    new_write_attempted = True
                    for offset in range(0, len(points), settings.rag_upsert_batch_size):
                        client.upsert(
                            self._collection,
                            points[offset:offset + settings.rag_upsert_batch_size],
                            wait=True,
                        )

                stored_revision, stored_count, stored = self._persist_revision(doc_id, revision, len(points))
                if not stored:
                    if new_write_attempted:
                        self._compensate_new_chunks(client, doc_id, revision)
                    return stored_revision, stored_count
            except Exception:
                if new_write_attempted:
                    self._compensate_new_chunks(client, doc_id, revision)
                raise
        return revision, len(points)

    def stats(self) -> dict:
        with closing(self._connect()) as conn:
            row = conn.execute(
                "SELECT COUNT(*), COALESCE(SUM(chunk_count), 0) FROM rag_index_revisions WHERE chunk_count > 0"
            ).fetchone()
        return {"docCount": row[0], "chunkCount": row[1]}

    def search(self, query: str, top_k: int = 3, doc_id: Optional[str] = None,
               category: Optional[str] = None) -> List[dict]:
        client = self._ensure_collection()
        conditions = []
        if doc_id:
            conditions.append(models.FieldCondition(key=PAYLOAD_DOC_ID, match=models.MatchValue(value=doc_id)))
        if category:
            conditions.append(models.FieldCondition(key=PAYLOAD_CATEGORY, match=models.MatchValue(value=category)))
        filter_ = models.Filter(must=conditions) if conditions else None
        window = _retrieval_window_size(top_k)
        vector = next(iter(self._embedding_model().query_embed(query)))
        prefetch = [models.Prefetch(
            query=[float(component) for component in vector],
            using=QDRANT_VECTOR_DENSE,
            filter=filter_,
            score_threshold=settings.rag_dense_threshold,
            limit=window,
        )]
        sparse = _sparse(query, query=True)
        if sparse.indices:
            prefetch.append(models.Prefetch(
                query=sparse,
                using=QDRANT_VECTOR_TERMS,
                filter=filter_,
                limit=window,
            ))

        points = client.query_points(
            self._collection, prefetch=prefetch, query=models.FusionQuery(fusion=models.Fusion.RRF),
            limit=window, with_payload=True,
        ).points
        hits = []
        seen = set()
        for point in points:
            payload = point.payload or {}
            identity = (payload.get(PAYLOAD_DOC_ID), payload.get(PAYLOAD_REVISION))
            if not identity[0] or (not doc_id and identity in seen):
                continue
            seen.add(identity)
            hits.append({**payload, "score": round(point.score, 5)})
            if len(hits) >= top_k:
                break
        return hits


rag_store = PersistentHybridRagStore()
