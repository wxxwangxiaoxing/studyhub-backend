package com.studyhub.domain.enums;

import lombok.Getter;

/**
 * 用户账号状态枚举（对应 sys_user.status）。
 */
@Getter
public enum UserStatus {

    ACTIVE(0, "正常"),
    MUTED(1, "禁言"),
    BANNED(2, "封禁");

    private final int code;
    private final String label;

    UserStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static UserStatus fromCode(int code) {
        for (UserStatus value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown UserStatus code: " + code);
    }

    public static UserStatus fromNameOrNull(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (UserStatus value : values()) {
            if (value.name().equalsIgnoreCase(name.trim())) {
                return value;
            }
        }
        return null;
    }
}
