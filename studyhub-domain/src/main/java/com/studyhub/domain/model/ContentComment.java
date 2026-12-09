package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 统一评论实体（对应 content_comment）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContentComment {

    private String id;
    private Integer targetType;
    private String targetId;
    private String parentId;
    private Long replyToUserId;
    private Long authorId;
    private String content;
    private Integer likeCount;
    private Boolean isDeleted;
    private LocalDateTime createdAt;
}
