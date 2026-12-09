package com.studyhub.common.constant;

import java.util.Map;

/**
 * 知识库文档与互动相关常量定义。
 */
public final class DocConstants {

    private DocConstants() {
    }

    public static final int SUMMARY_AUTO_MAX_LENGTH = 140;
    public static final int MAX_TAGS_COUNT = 5;

    public static final Map<String, String> SORT_COLUMN_WHITELIST = Map.of(
            "updatedAt", "updated_at",
            "viewCount", "view_count",
            "likeCount", "like_count",
            "createdAt", "created_at"
    );

    public static final String DEFAULT_SORT_COLUMN = "updated_at";

    public static final String MSG_DOC_NOT_FOUND = "文档不存在";
    public static final String MSG_DOC_FORBIDDEN = "无权访问或操作该文档";
    public static final String MSG_DRAFT_QUERY_FORBIDDEN = "仅允许登录作者本人查询草稿";
    public static final String MSG_INVALID_CATEGORY = "不支持的文档分类";
    public static final String MSG_INVALID_STATUS = "仅支持保存为草稿或正式发布";
    public static final String MSG_TOO_MANY_TAGS = "标签数量不能超过 5 个";
}
