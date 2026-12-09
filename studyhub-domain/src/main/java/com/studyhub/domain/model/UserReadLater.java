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
public class UserReadLater {

    private String id;
    private Long userId;
    private Integer itemKind;
    private String refId;
    private String title;
    private String sourceLabel;
    private String targetUrl;
    private Boolean isExternal;
    private LocalDateTime createdAt;
}
