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
public class PortalAiTool {

    private String id;
    private Long ownerId;
    private String name;
    private Integer category;
    private String tag;
    private String description;
    private String url;
    private Boolean enabled;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}
