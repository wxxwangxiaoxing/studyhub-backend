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
public class HotNewsItem {

    private String id;
    private String sourceKey;
    private String sourceLabel;
    private String title;
    private String aiSummary;
    private String tag;
    private String heatText;
    private String url;
    private String urlHash;
    private Boolean isPinned;
    private Boolean isBlocked;
    private String batchId;
    private LocalDateTime publishedAt;
}
