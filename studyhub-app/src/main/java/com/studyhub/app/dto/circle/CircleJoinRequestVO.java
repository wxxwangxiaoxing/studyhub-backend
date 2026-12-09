package com.studyhub.app.dto.circle;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class CircleJoinRequestVO {

    private String id;
    private String circleId;
    private Long applicantId;
    private String applicantName;
    private String applicantAvatar;
    private String reason;
    private String status;
    private LocalDateTime createdAt;
}
