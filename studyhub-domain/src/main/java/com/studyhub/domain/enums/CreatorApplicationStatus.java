package com.studyhub.domain.enums;

/**
 * 创作者申请状态，编码与 creator_application.status 保持兼容。
 */
public enum CreatorApplicationStatus {

    PENDING(0),
    APPROVED(1),
    REJECTED(2);

    private final int code;

    CreatorApplicationStatus(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    public static CreatorApplicationStatus fromCode(int code) {
        for (CreatorApplicationStatus value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown CreatorApplicationStatus code: " + code);
    }

    public static CreatorApplicationStatus fromCodeOrNull(Integer code) {
        return code == null ? null : fromCode(code);
    }

    public static CreatorApplicationStatus fromNameOrNull(String name) {
        if (name == null || name.isBlank() || "ALL".equalsIgnoreCase(name.trim())) {
            return null;
        }
        for (CreatorApplicationStatus value : values()) {
            if (value.name().equalsIgnoreCase(name.trim())) {
                return value;
            }
        }
        return null;
    }
}
