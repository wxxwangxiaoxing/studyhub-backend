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
public class UserHonorBadge {

    private Long id;
    private Long userId;
    private String badgeCode;
    private Integer currentValue;
    private Boolean isUnlocked;
    private LocalDateTime unlockedAt;
    private Boolean isPinned;
    private Integer pinOrder;
}
