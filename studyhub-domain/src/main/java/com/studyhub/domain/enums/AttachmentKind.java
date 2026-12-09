package com.studyhub.domain.enums;

import lombok.Getter;

/**
 * 文档附件类型枚举（对应 doc_attachment.kind）。
 */
@Getter
public enum AttachmentKind {

    PDF(0, "PDF"),
    IMAGE(1, "IMAGE"),
    ARCHIVE(2, "ARCHIVE");

    private final int code;
    private final String label;

    AttachmentKind(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static AttachmentKind fromCode(int code) {
        for (AttachmentKind value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown AttachmentKind code: " + code);
    }
}
