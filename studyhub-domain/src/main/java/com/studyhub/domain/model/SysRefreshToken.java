package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Refresh Token 持久化领域模型（对应 sys_refresh_token）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SysRefreshToken {

    private Long id;
    private Long userId;
    private String jti;
    private String tokenHash;
    private String deviceInfo;
    private String clientIp;
    private LocalDateTime expiresAt;
    private LocalDateTime revokedAt;
    private LocalDateTime createdAt;
}
