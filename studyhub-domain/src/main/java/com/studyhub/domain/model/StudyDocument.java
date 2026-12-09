package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 知识库学习文档实体（对应 study_document）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudyDocument {

    private String id;
    private Long authorId;
    private String title;
    private String summary;
    private String summarySource;
    private String contentMd;
    private String category;
    private String tagsJson;
    private Integer status;
    private Long version;
    private Boolean aiIndexed;
    private Integer viewCount;
    private Integer likeCount;
    private Integer commentCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime deletedAt;
    private Long deletedBy;
    private Integer deletedStatus;
    private LocalDateTime purgeAt;
}
