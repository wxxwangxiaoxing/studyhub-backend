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
public class AiChatMessage {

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
    private LocalDateTime createdAt;
}
