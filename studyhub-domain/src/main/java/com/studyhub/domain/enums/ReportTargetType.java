package com.studyhub.domain.enums;

import lombok.Getter;

@Getter
public enum ReportTargetType {

    DOCUMENT(0, "文档"),
    TOPIC(1, "话题"),
    COMMENT(2, "评论");

    private final int code;
    private final String label;

    ReportTargetType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static ReportTargetType fromCode(int code) {
        for (ReportTargetType v : values()) {
            if (v.code == code) {
                return v;
            }
        }
        throw new IllegalArgumentException("Unknown ReportTargetType: " + code);
    }

    public static ReportTargetType fromNameOrNull(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (ReportTargetType v : values()) {
            if (v.name().equalsIgnoreCase(name.trim())) {
                return v;
            }
        }
        return null;
    }
}
