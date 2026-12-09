package com.studyhub.app.dto.admin;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class AdminJoinRequestVO {
    private String id;
    private String applicantName;
    private String reason;
    private LocalDateTime appliedAt;
}
