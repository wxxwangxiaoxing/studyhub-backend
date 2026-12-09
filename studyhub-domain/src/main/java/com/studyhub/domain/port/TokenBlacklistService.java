package com.studyhub.domain.port;

/**
 * Access Token 黑名单端口（用于主动登出或改密后立即失效未过期的 Access JWT）。
 */
public interface TokenBlacklistService {

    void blacklist(String jti, long ttlSeconds);

    boolean isBlacklisted(String jti);
}
