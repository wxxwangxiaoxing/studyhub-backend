package com.studyhub.domain.enums;

import lombok.Getter;

/**
 * 评论目标类型枚举（对应 content_comment.target_type）。
 */
@Getter
public enum CommentTargetType {

    DOCUMENT(0, "文档"),
    TOPIC(1, "话题");

    private final int code;
    private final String label;

    CommentTargetType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static CommentTargetType fromCode(int code) {
        for (CommentTargetType value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown CommentTargetType code: " + code);
    }
}
