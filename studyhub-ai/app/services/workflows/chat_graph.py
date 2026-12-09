"""流式问答图：LLM 节点只产生领域事件，SSE 由传输层编码。"""

from typing import Any, TypedDict

from langchain_core.runnables import RunnableConfig
from langgraph.config import get_stream_writer
from langgraph.graph import END, START, StateGraph

from app.prompts import CHAT_SYSTEM_PROMPT
from app.services.llm_client import LLMEvent, stream_chat_events


class ChatState(TypedDict, total=False):
    prompt: str
    system_prompt: str
    citations: list[dict] | None
    history: list[dict] | None


async def complete_chat(state: ChatState, config: RunnableConfig) -> dict[str, Any]:
    writer = get_stream_writer()
    async for event in stream_chat_events(
        state["prompt"],
        state.get("system_prompt", CHAT_SYSTEM_PROMPT),
        state.get("citations"),
        state.get("history"),
    ):
        writer({"event": event.name, "data": event.data})
    return {}


def build_chat_graph():
    builder = StateGraph(ChatState)
    builder.add_node("complete", complete_chat)
    builder.add_edge(START, "complete")
    builder.add_edge("complete", END)
    return builder.compile()


chat_graph = build_chat_graph()


async def stream_chat_events_graph(
    prompt: str,
    system_prompt: str = CHAT_SYSTEM_PROMPT,
    citations: list[dict] | None = None,
    history: list[dict] | None = None,
):
    async for event in chat_graph.astream(
        {"prompt": prompt, "system_prompt": system_prompt, "citations": citations, "history": history},
        stream_mode="custom",
    ):
        yield LLMEvent(event["event"], event["data"])
