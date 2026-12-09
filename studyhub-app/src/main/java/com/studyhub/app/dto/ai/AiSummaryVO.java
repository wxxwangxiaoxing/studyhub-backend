package com.studyhub.app.dto.ai;

import com.studyhub.domain.port.AiGatewayClient.AiUsage;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AiSummaryVO {

    private String targetType;
    private String targetId;
    private String sourceVersion;
    private String summaryMd;
    private String status;
    private AiUsage usage;
    private LocalDateTime createdAt;
}
