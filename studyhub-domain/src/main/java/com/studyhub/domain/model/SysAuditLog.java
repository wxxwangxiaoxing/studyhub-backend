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
public class SysAuditLog {

    private String id;
    private Long operatorId;
    private String actionType;
    private String target;
    private String detail;
    private String clientIp;
    private LocalDateTime createdAt;
}
