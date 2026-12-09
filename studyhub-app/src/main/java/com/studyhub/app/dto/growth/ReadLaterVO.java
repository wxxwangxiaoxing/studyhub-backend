package com.studyhub.app.dto.growth;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class ReadLaterVO {

    private String id;
    private String itemKind;
    private String refId;
    private String title;
    private String sourceLabel;
    private String targetUrl;
    private Boolean isExternal;
    private LocalDateTime createdAt;
}
