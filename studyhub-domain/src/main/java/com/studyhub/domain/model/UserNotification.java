package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 站内通知实体（对应 user_notification）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserNotification {

    private String id;
    private Long recipientId;
    private Long actorId;
    private Integer category;
    private String eventType;
    private String title;
    private String contentPreview;
    private String targetRoute;
    private Boolean isRead;
    private String dedupKey;
    private LocalDateTime createdAt;
}
