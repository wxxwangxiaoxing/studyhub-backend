package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 统一异步任务聚合，对应 async_task。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AsyncTask {

    private String id;
    private String type;
    private String status;
    private Integer progress;
    private Integer attempt;
    private Integer maxAttempts;
    private LocalDateTime nextAttemptAt;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private String errorCode;
    private String errorMessage;
    private String resultJson;
    private String payloadJson;
    private String idempotencyKey;
    private String claimToken;
    private LocalDateTime leaseUntil;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
