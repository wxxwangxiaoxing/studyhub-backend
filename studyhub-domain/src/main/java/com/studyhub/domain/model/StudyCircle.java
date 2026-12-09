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
public class StudyCircle {

    private String id;
    private String name;
    private String slug;
    private String category;
    private Integer joinPolicy;
    private Integer status;
    private String description;
    private String avatarUrl;
    private Long ownerId;
    private Integer memberCount;
    private Integer topicCount;
    private Boolean recommended;
    private String rulesJson;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
