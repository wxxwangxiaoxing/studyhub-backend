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
public class SysAnnouncement {

    private Long id;
    private String badge;
    private String content;
    private String linkText;
    private String linkUrl;
    private Boolean isActive;
    private Long updatedBy;
    private LocalDateTime updatedAt;
}
