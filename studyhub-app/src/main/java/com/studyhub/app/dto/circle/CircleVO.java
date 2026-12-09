package com.studyhub.app.dto.circle;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class CircleVO {

    private String id;
    private String name;
    private String slug;
    private String category;
    private String joinPolicy;
    private String status;
    private String description;
    private String avatarUrl;
    private Long ownerId;
    private String ownerName;
    private Integer memberCount;
    private Integer topicCount;
    private Boolean recommended;
    private List<String> rules;
    private Boolean joined;
    private Boolean hasPendingRequest;
    private LocalDateTime createdAt;
}
