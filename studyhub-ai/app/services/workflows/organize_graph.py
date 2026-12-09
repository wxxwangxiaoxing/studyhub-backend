"""文档整理图：解析、LLM 调用与结果校验分节点执行。"""

import asyncio
from typing import TypedDict

from langgraph.graph import END, START, StateGraph

from app.services import doc_parser
from app.services.llm_client import chat_completion_with_usage, local_usage


class OrganizeState(TypedDict, total=False):
    filename: str
    raw_bytes: bytes
    allowed_categories: list[str]
    default_category: str
    raw_text: str
    fallback: dict
    reply: str | None
    usage: dict
    result: dict


async def parse_node(state: OrganizeState) -> dict:
    fallback, raw_text = await asyncio.to_thread(
        doc_parser._parse_and_build_fallback,
        state["filename"],
        state["raw_bytes"],
        state["allowed_categories"],
        state["default_category"],
    )
    return {"fallback": fallback, "raw_text": raw_text}


async def llm_node(state: OrganizeState) -> dict:
    if not state.get("raw_text"):
        return {"reply": None, "usage": local_usage()}
    reply, usage = await chat_completion_with_usage(
        doc_parser.build_organize_prompt(
            state["filename"], state["raw_text"], state["allowed_categories"]
        )
    )
    return {"reply": reply, "usage": usage}


async def validate_node(state: OrganizeState) -> dict:
    result = await asyncio.to_thread(
        doc_parser.validate_organize_reply,
        state.get("reply"),
        state["fallback"],
        state["allowed_categories"],
    )
    usage = state.get("usage") if state.get("reply") is not None else local_usage()
    return {"result": {**result, "usage": usage}}


def build_organize_graph():
    builder = StateGraph(OrganizeState)
    builder.add_node("parse", parse_node)
    builder.add_node("complete", llm_node)
    builder.add_node("validate", validate_node)
    builder.add_edge(START, "parse")
    builder.add_edge("parse", "complete")
    builder.add_edge("complete", "validate")
    builder.add_edge("validate", END)
    return builder.compile()


organize_graph = build_organize_graph()


async def organize_document_graph(
    filename: str,
    raw_bytes: bytes,
    allowed_categories: list[str],
    default_category: str,
) -> dict:
    result = await organize_graph.ainvoke({
        "filename": filename,
        "raw_bytes": raw_bytes,
        "allowed_categories": allowed_categories,
        "default_category": default_category,
    })
    return result["result"]
