package com.studyhub.app.dto.ai;

import com.studyhub.domain.port.AiGatewayClient.AiUsage;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AiChatMessageVO {

    private String id;
    private String sessionId;
    private String role;
    private String content;
    private String citationsJson;
    private Integer feedback;
    private String modelName;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private String usageSource;
    private Integer llmLatencyMs;
    private AiUsage usage;
    private LocalDateTime createdAt;
}
