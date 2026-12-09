package com.studyhub.app.dto.portal;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class HotNewsItemVO {

    private String id;
    private String sourceKey;
    private String sourceLabel;
    private String title;
    private String aiSummary;
    private String tag;
    private String heatText;
    private String url;
    private Boolean isPinned;
    private Boolean isBlocked;
    private Boolean inReadLater;
    private LocalDateTime publishedAt;
}
