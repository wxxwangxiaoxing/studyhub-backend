package com.studyhub.app.dto.comment;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class CommentVO {

    private String id;
    private String parentId;
    private Long authorId;
    private String authorName;
    private String authorAvatar;
    private Long replyToUserId;
    private String replyToUserName;
    private String content;
    private Integer likeCount;
    private LocalDateTime createdAt;
    private List<CommentVO> replies;
}
