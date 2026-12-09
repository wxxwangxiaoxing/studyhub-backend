"""热榜速读图，复用问答图节点以保持主备降级与事件语义。"""

from langgraph.graph import END, START, StateGraph

from app.prompts import SPEED_READ_SYSTEM_PROMPT, build_speed_read_prompt
from app.services.llm_client import LLMEvent
from app.services.workflows.chat_graph import ChatState, complete_chat


def build_speed_read_graph():
    builder = StateGraph(ChatState)
    builder.add_node("summarize", complete_chat)
    builder.add_edge(START, "summarize")
    builder.add_edge("summarize", END)
    return builder.compile()


speed_read_graph = build_speed_read_graph()


async def stream_speed_read_events_graph(title: str, url: str):
    prompt = build_speed_read_prompt(title, url)
    async for event in speed_read_graph.astream(
        {"prompt": prompt, "system_prompt": SPEED_READ_SYSTEM_PROMPT},
        stream_mode="custom",
    ):
        yield LLMEvent(event["event"], event["data"])
