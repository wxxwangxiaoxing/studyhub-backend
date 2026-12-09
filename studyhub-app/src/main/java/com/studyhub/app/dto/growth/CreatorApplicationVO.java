package com.studyhub.app.dto.growth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatorApplicationVO {

    private Long id;
    private Long userId;
    private String username;
    private String displayName;
    private String avatar;
    private String specialty;
    private String sampleDocUrl;
    private String reason;
    private String status;
    private String reviewNote;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;
}
