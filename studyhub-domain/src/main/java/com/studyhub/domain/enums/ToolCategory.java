package com.studyhub.domain.enums;

import lombok.Getter;

@Getter
public enum ToolCategory {

    CHAT(0, "对话模型"),
    CODING(1, "AI编程"),
    UTILITY(2, "效率工具");

    private final int code;
    private final String label;

    ToolCategory(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static ToolCategory fromCode(int code) {
        for (ToolCategory v : values()) {
            if (v.code == code) {
                return v;
            }
        }
        throw new IllegalArgumentException("Unknown ToolCategory: " + code);
    }

    public static ToolCategory fromNameOrNull(String name) {
        if (name == null || name.isBlank() || "ALL".equalsIgnoreCase(name.trim())) {
            return null;
        }
        for (ToolCategory v : values()) {
            if (v.name().equalsIgnoreCase(name.trim())) {
                return v;
            }
        }
        return null;
    }
}
