package com.studyhub.app.dto.admin;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AgentPolicyVO {
    private String modelName;
    private Integer maxBatchItems;
    private Boolean autoTranslateZh;
    private Boolean autoCirclePrompt;
    private String blockedKeywords;
    private LocalDateTime updatedAt;
}
