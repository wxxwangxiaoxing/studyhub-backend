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
public class HotNewsSource {

    private String id;
    private String name;
    private String sourceKey;
    private String sourceType;
    private String sourceUrl;
    private Integer maxItems;
    private Boolean enabled;
    private Integer intervalMinutes;
    private LocalDateTime lastSyncAt;
    private Integer lastStatus;
    private String lastError;
    private Integer fetchedCount;
}
