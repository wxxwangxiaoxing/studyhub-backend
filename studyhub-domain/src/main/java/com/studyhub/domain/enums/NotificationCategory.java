package com.studyhub.domain.enums;

import lombok.Getter;

/**
 * 站内通知分类枚举（对应 user_notification.category）。
 */
@Getter
public enum NotificationCategory {

    INTERACTION(0, "互动"),
    LIKE(1, "点赞"),
    CIRCLE(2, "圈子"),
    HONOR(3, "荣誉"),
    SYSTEM(4, "系统");

    private final int code;
    private final String label;

    NotificationCategory(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static NotificationCategory fromCode(int code) {
        for (NotificationCategory value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown NotificationCategory code: " + code);
    }

    public static NotificationCategory fromNameOrNull(String name) {
        if (name == null || name.isBlank() || "ALL".equalsIgnoreCase(name.trim())) {
            return null;
        }
        for (NotificationCategory value : values()) {
            if (value.name().equalsIgnoreCase(name.trim())) {
                return value;
            }
        }
        return null;
    }
}
