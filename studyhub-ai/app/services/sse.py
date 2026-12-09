"""SSE 编解码与流式响应工具。"""

import json


def sse_event(event: str, data: dict) -> str:
    return f"event: {event}\ndata: {json.dumps(data, ensure_ascii=False)}\n\n"


def encode_event(event) -> str:
    """将领域事件或兼容的 SSE 字符串原样编码。"""
    if isinstance(event, str):
        return event
    return sse_event(event.name, event.data)
