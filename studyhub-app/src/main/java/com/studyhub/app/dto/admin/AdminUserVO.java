package com.studyhub.app.dto.admin;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class AdminUserVO {
    private Long id;
    private String username;
    private String displayName;
    private String email;
    private String avatar;
    private String role;
    private List<String> roleCodes;
    private String status;
    private LocalDateTime mutedUntil;
    private long docCount;
    private long topicCount;
    private List<String> badges;
    private LocalDateTime lastActiveAt;
}
