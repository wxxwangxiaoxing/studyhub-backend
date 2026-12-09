package com.studyhub.app.dto.admin;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AdminCircleVO {
    private String id;
    private String name;
    private String category;
    private String description;
    private Long ownerId;
    private String ownerName;
    private String joinPolicy;
    private String status;
    private int memberCount;
    private int topicCount;
    private Boolean recommended;
    private List<AdminJoinRequestVO> pendingRequests;
}
