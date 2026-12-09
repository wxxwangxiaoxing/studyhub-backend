package com.studyhub.common.constant;

/**
 * 评论模块常量定义。
 */
public final class CommentConstants {

    private CommentConstants() {
    }

    public static final int MAX_CONTENT_LENGTH = 2000;

    public static final String MSG_COMMENT_NOT_FOUND = "评论不存在";
    public static final String MSG_COMMENT_FORBIDDEN = "无权删除该评论";
    public static final String MSG_PARENT_COMMENT_INVALID = "父评论不存在或不属于当前内容";
}
