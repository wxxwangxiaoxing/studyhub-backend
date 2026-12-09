package com.studyhub.app.dto.governance;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AnnouncementVO {

    private Long id;
    private String badge;
    private String content;
    private String linkText;
    private String linkUrl;
    private Boolean isActive;
    private Long updatedBy;
    private LocalDateTime updatedAt;
}
