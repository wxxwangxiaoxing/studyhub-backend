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
public class AiChatSession {

    private String id;
    private Long userId;
    private String title;
    private String scope;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
