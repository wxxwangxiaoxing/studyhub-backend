package com.studyhub.app.dto.ai;

import com.studyhub.domain.port.AiGatewayClient.AiUsage;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AiSummaryJobVO {

    private String jobId;
    private String type;
    private String status;
    private Integer progress;
    private Integer attempt;
    private Integer maxAttempts;
    private String errorCode;
    private String errorMessage;
    private String targetType;
    private String targetId;
    private String sourceVersion;
    private String summaryStatus;
    private String summaryMd;
    private AiUsage usage;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
