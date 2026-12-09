package com.studyhub.domain.enums;

import lombok.Getter;

/**
 * 文档互动类型枚举（对应 doc_reaction.reaction_type）。
 */
@Getter
public enum ReactionType {

    LIKE(0, "点赞"),
    SAVE(1, "收藏");

    private final int code;
    private final String label;

    ReactionType(int code, String label) {
        this.code = code;
        this.label = label;
    }
}
