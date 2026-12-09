package com.studyhub.domain.enums;

import lombok.Getter;

@Getter
public enum CircleStatus {

    ACTIVE(0, "正常"),
    ARCHIVED(1, "已归档");

    private final int code;
    private final String label;

    CircleStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static CircleStatus fromCode(int code) {
        for (CircleStatus v : values()) {
            if (v.code == code) {
                return v;
            }
        }
        throw new IllegalArgumentException("Unknown CircleStatus: " + code);
    }
}
