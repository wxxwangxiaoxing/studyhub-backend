package com.studyhub.domain.enums;

import lombok.Getter;

/**
 * 文档发布状态枚举（对应 study_document.status）。
 */
@Getter
public enum DocStatus {

    DRAFT(0, "草稿"),
    PUBLISHED(1, "已发布"),
    TAKEN_DOWN(2, "已下架");

    private final int code;
    private final String label;

    DocStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static DocStatus fromCode(int code) {
        for (DocStatus value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown DocStatus code: " + code);
    }

    public static DocStatus fromNameOrNull(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (DocStatus value : values()) {
            if (value.name().equalsIgnoreCase(name.trim())) {
                return value;
            }
        }
        return null;
    }
}
