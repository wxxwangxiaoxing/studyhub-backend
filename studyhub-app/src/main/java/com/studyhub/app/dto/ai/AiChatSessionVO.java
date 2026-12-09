package com.studyhub.app.dto.ai;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AiChatSessionVO {

    private String id;
    private String title;
    private String scope;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
