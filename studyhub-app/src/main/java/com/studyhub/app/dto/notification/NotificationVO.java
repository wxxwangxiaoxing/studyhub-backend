package com.studyhub.app.dto.notification;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class NotificationVO {

    private String id;
    private Long actorId;
    private String actorName;
    private String actorAvatar;
    private String category;
    private String eventType;
    private String title;
    private String contentPreview;
    private String targetRoute;
    private Boolean isRead;
    private LocalDateTime createdAt;
}
