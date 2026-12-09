package com.studyhub.domain.enums;

import lombok.Getter;

@Getter
public enum ReportStatus {

    PENDING(0, "待处理"),
    RESOLVED(1, "已处理"),
    IGNORED(2, "已忽略");

    private final int code;
    private final String label;

    ReportStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static ReportStatus fromCode(int code) {
        for (ReportStatus v : values()) {
            if (v.code == code) {
                return v;
            }
        }
        throw new IllegalArgumentException("Unknown ReportStatus: " + code);
    }

    public static ReportStatus fromNameOrNull(String name) {
        if (name == null || name.isBlank() || "ALL".equalsIgnoreCase(name.trim())) {
            return null;
        }
        for (ReportStatus v : values()) {
            if (v.name().equalsIgnoreCase(name.trim())) {
                return v;
            }
        }
        return null;
    }
}
