package com.studyhub.domain.enums;

import lombok.Getter;

@Getter
public enum BadgeTier {

    BRONZE(0, "青铜"),
    SILVER(1, "白银"),
    GOLD(2, "黄金"),
    LEGEND(3, "传奇");

    private final int code;
    private final String label;

    BadgeTier(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static BadgeTier fromCode(int code) {
        for (BadgeTier v : values()) {
            if (v.code == code) {
                return v;
            }
        }
        throw new IllegalArgumentException("Unknown BadgeTier: " + code);
    }
}
