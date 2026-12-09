package com.studyhub.domain.enums;

import lombok.Getter;

@Getter
public enum CircleJoinStatus {

    PENDING(0, "待审批"),
    APPROVED(1, "已通过"),
    REJECTED(2, "已拒绝");

    private final int code;
    private final String label;

    CircleJoinStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static CircleJoinStatus fromCode(int code) {
        for (CircleJoinStatus v : values()) {
            if (v.code == code) {
                return v;
            }
        }
        throw new IllegalArgumentException("Unknown CircleJoinStatus: " + code);
    }

    public static CircleJoinStatus fromNameOrNull(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (CircleJoinStatus v : values()) {
            if (v.name().equalsIgnoreCase(name.trim())) {
                return v;
            }
        }
        return null;
    }
}
