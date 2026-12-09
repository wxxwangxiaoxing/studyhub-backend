package com.studyhub.app.dto.governance;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class ReportVO {

    private String id;
    private Long reporterId;
    private String reporterName;
    private String targetType;
    private String targetId;
    private String targetTitle;
    private String targetAuthorName;
    private String reason;
    private String detail;
    private String snapshot;
    private String status;
    private Long resolverId;
    private String resolutionNote;
    private LocalDateTime createdAt;
    private LocalDateTime resolvedAt;
}
