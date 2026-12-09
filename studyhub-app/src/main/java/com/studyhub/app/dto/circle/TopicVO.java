package com.studyhub.app.dto.circle;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class TopicVO {

    private String id;
    private String circleId;
    private String circleName;
    private Long authorId;
    private String authorName;
    private String authorAvatar;
    private String kind;
    private String title;
    private String contentMd;
    private List<String> tags;
    private String relatedDocId;
    private List<String> images;
    private Boolean isPinned;
    private Boolean isEssence;
    private Integer likeCount;
    private Integer replyCount;
    private LocalDateTime createdAt;
}
