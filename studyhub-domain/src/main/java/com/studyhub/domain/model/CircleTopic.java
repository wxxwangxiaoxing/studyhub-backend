package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CircleTopic {

    private String id;
    private String circleId;
    private Long authorId;
    private Integer kind;
    private String title;
    private String contentMd;
    private String tagsJson;
    private String relatedDocId;
    private String imagesJson;
    private Boolean isPinned;
    private Boolean isEssence;
    private Integer likeCount;
    private Integer replyCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
