package com.studyhub.domain.enums;

import lombok.Getter;

@Getter
public enum ReadLaterKind {

    DOC(0, "文档"),
    NEWS(1, "热榜资讯"),
    TOPIC(2, "圈子话题");

    private final int code;
    private final String label;

    ReadLaterKind(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static ReadLaterKind fromCode(int code) {
        for (ReadLaterKind v : values()) {
            if (v.code == code) {
                return v;
            }
        }
        throw new IllegalArgumentException("Unknown ReadLaterKind: " + code);
    }

    public static ReadLaterKind fromNameOrNull(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (ReadLaterKind v : values()) {
            if (v.name().equalsIgnoreCase(name.trim())) {
                return v;
            }
        }
        return null;
    }
}
