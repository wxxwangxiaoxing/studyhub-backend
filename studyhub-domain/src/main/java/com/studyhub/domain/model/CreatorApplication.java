package com.studyhub.domain.model;

import com.studyhub.domain.enums.CreatorApplicationStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatorApplication {

    private Long id;
    private Long userId;
    private String specialty;
    private String sampleDocUrl;
    private String reason;
    private CreatorApplicationStatus status;
    private Long reviewerId;
    private String reviewNote;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
