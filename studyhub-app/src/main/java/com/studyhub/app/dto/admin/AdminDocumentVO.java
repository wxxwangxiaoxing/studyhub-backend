package com.studyhub.app.dto.admin;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AdminDocumentVO {
    private String id;
    private String title;
    private String authorName;
    private String category;
    private String status;
    private long attachmentCount;
    private long archiveCount;
    private Boolean aiIndexed;
    private int viewCount;
    private LocalDateTime updatedAt;
}
