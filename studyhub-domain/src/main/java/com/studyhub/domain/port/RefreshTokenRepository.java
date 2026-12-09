package com.studyhub.domain.port;

import com.studyhub.domain.model.SysRefreshToken;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Refresh Token 持久化仓储端口。
 */
public interface RefreshTokenRepository {

    void insert(SysRefreshToken token);

    Optional<SysRefreshToken> findByTokenHash(String tokenHash);

    int revokeByJti(String jti, LocalDateTime revokedAt);

    void revokeAllByUserId(Long userId, LocalDateTime revokedAt);
}
