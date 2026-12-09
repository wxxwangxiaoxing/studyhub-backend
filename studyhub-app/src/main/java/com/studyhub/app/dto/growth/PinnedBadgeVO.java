package com.studyhub.app.dto.growth;

import java.time.LocalDateTime;

/** 作者名片可公开展示的徽章字段。 */
public record PinnedBadgeVO(String code, String name, String description, String tier,
                            String imagePath, LocalDateTime unlockedAt) {
}
