package com.studyhub.app.dto.governance;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AuditLogVO {

    private String id;
    private Long operatorId;
    private String operatorName;
    private String actionType;
    private String target;
    private String detail;
    private String clientIp;
    private LocalDateTime createdAt;
}
