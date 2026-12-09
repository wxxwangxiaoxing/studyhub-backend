package com.studyhub.domain.enums;

import lombok.Getter;

@Getter
public enum CircleMemberRole {

    OWNER(0, "圈主"),
    ADMIN(1, "管理员"),
    MEMBER(2, "普通成员");

    private final int code;
    private final String label;

    CircleMemberRole(int code, String label) {
        this.code = code;
        this.label = label;
    }
}
