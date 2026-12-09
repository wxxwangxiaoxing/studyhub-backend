package com.studyhub.domain.enums;

import lombok.Getter;

@Getter
public enum TopicKind {

    QUESTION(0, "提问"),
    SHARE(1, "分享"),
    DISCUSSION(2, "讨论");

    private final int code;
    private final String label;

    TopicKind(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static TopicKind fromCode(int code) {
        for (TopicKind v : values()) {
            if (v.code == code) {
                return v;
            }
        }
        throw new IllegalArgumentException("Unknown TopicKind: " + code);
    }

    public static TopicKind fromNameOrNull(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (TopicKind v : values()) {
            if (v.name().equalsIgnoreCase(name.trim())) {
                return v;
            }
        }
        return null;
    }
}
