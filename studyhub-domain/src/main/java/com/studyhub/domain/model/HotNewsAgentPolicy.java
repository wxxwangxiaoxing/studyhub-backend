package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 热榜智能体全局策略（单例配置）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HotNewsAgentPolicy {

    private Long id;
    private String modelName;
    private Integer maxBatchItems;
    private Boolean autoTranslateZh;
    private Boolean autoCirclePrompt;
    private String blockedKeywords;
    private Long updatedBy;
    private LocalDateTime updatedAt;
}
