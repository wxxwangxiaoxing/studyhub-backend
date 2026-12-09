package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 平台用户领域模型（对应 sys_user）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SysUser {

    private Long id;
    private String username;
    private String displayName;
    private String email;
    private String passwordHash;
    private Integer status;
    private String avatar;
    private String title;
    private String bio;
    private String interestsJson;
    private Boolean twoFactorEnabled;
    private Boolean emailDigestEnabled;
    private Integer streakDays;
    private LocalDate lastCheckinDate;
    private LocalDateTime lastLoginAt;
    private LocalDateTime mutedUntil;
    private String lastLoginIp;
    private LocalDateTime passwordUpdatedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
