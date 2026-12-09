package com.studyhub.app.dto.ai;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 智能体日志视图对象。
 */
@Data
@Builder
public class HotNewsAgentLogVO {

    private String id;
    private String triggeredBy;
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
    private String status;
    private String message;
}
