package com.studyhub.app.dto.portal;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class HotNewsSourceVO {
    private String id;
    private String name;
    private String key;
    private String sourceKey;
    private String sourceType;
    private String sourceUrl;
    private Integer maxItems;
    private Boolean enabled;
    private Integer intervalMinutes;
    private LocalDateTime lastSyncAt;
    private String lastStatus;
    private String lastError;
    private Integer fetchedCount;
}
