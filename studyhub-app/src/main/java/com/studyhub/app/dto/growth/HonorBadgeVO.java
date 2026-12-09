package com.studyhub.app.dto.growth;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class HonorBadgeVO {

    private String code;
    private String name;
    private String description;
    private String category;
    private String tier;
    private String imagePath;
    private Integer currentValue;
    private Integer targetValue;
    private Boolean isUnlocked;
    private LocalDateTime unlockedAt;
    private Boolean isPinned;
    private Integer pinOrder;
    private Boolean isManual;
}
