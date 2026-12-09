package com.studyhub.app.dto.notification;

import lombok.Builder;
import lombok.Data;

import java.util.Map;

@Data
@Builder
public class UnreadCountVO {

    private long total;
    private Map<String, Long> byCategory;
}
