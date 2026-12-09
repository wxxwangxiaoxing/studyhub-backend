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
public class ContentReport {

    private String id;
    private Long reporterId;
    private Integer targetType;
    private String targetId;
    private String targetTitle;
    private String reason;
    private String detail;
    private String snapshot;
    private Integer status;
    private Long resolverId;
    private String resolutionNote;
    private LocalDateTime createdAt;
    private LocalDateTime resolvedAt;
}
