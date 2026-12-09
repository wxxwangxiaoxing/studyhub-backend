package com.studyhub.infra.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * 按 SSE 规范解析事件行。
 */
public final class SseParser {

    private String event = "message";
    private final List<String> data = new ArrayList<>();

    public SseEvent consumeLine(String line) {
        if (line == null) {
            return dispatch();
        }
        if (line.isEmpty()) {
            return dispatch();
        }
        if (line.startsWith(":")) {
            return null;
        }
        int colon = line.indexOf(':');
        String field = colon < 0 ? line : line.substring(0, colon);
        String value = colon < 0 ? "" : line.substring(colon + 1);
        if (value.startsWith(" ")) {
            value = value.substring(1);
        }
        if ("event".equals(field)) {
            event = value;
        } else if ("data".equals(field)) {
            data.add(value);
        }
        return null;
    }

    public SseEvent dispatch() {
        SseEvent result = data.isEmpty() ? null : new SseEvent(event, String.join("\n", data));
        event = "message";
        data.clear();
        return result;
    }

    public record SseEvent(String event, String data) {
    }
}
