"""RAG 检索图，阻塞的 Qdrant 调用在线程中执行。"""

import asyncio
from typing import TypedDict

from langgraph.graph import END, START, StateGraph

from app.services.rag_store import rag_store


class RagState(TypedDict):
    query: str
    limit: int
    doc_id: str | None
    category: str | None
    hits: list[dict]
    store: object


async def search_node(state: RagState) -> dict:
    hits = await asyncio.to_thread(
        state["store"].search, state["query"], state["limit"], state["doc_id"], state["category"]
    )
    return {"hits": hits}


def build_rag_search_graph():
    builder = StateGraph(RagState)
    builder.add_node("search", search_node)
    builder.add_edge(START, "search")
    builder.add_edge("search", END)
    return builder.compile()


rag_search_graph = build_rag_search_graph()


async def search_rag_graph(query: str, limit: int = 10, doc_id: str | None = None,
                           category: str | None = None, store=None) -> list[dict]:
    result = await rag_search_graph.ainvoke(
        {"query": query, "limit": limit, "doc_id": doc_id, "category": category,
         "store": store or rag_store}
    )
    return result["hits"]
