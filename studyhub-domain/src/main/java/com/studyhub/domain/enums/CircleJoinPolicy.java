package com.studyhub.domain.enums;

import lombok.Getter;

@Getter
public enum CircleJoinPolicy {

    PUBLIC(0, "公开加入"),
    APPROVAL(1, "需审批");

    private final int code;
    private final String label;

    CircleJoinPolicy(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static CircleJoinPolicy fromCode(int code) {
        for (CircleJoinPolicy v : values()) {
            if (v.code == code) {
                return v;
            }
        }
        throw new IllegalArgumentException("Unknown CircleJoinPolicy: " + code);
    }

    public static CircleJoinPolicy fromNameOrNull(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (CircleJoinPolicy v : values()) {
            if (v.name().equalsIgnoreCase(name.trim())) {
                return v;
            }
        }
        return null;
    }
}
