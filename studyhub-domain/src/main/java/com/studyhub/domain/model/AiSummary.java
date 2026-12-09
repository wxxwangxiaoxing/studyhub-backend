package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * AI 总结结果，对应 ai_summary。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiSummary {

    private String id;
    private String targetType;
    private String targetId;
    private String sourceVersion;
    private String summaryMd;
    private String status;
    private String taskId;
    private String modelName;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private String usageSource;
    private Integer latencyMs;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
