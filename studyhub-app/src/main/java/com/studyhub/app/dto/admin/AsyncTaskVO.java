package com.studyhub.app.dto.admin;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class AsyncTaskVO {

    private String jobId;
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
    private JsonNode result;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
