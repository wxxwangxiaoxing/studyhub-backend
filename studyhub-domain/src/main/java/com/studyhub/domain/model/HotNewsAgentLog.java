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
public class HotNewsAgentLog {

    private String id;
    private Integer triggeredBy;
    private LocalDateTime startedAt;
    private Integer durationMs;
    private Integer fetchedRaw;
    private Integer publishedCount;
    private Integer tokensUsed;
    private String modelName;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private String usageSource;
    private Integer llmLatencyMs;
    private Integer status;
    private String message;
}
