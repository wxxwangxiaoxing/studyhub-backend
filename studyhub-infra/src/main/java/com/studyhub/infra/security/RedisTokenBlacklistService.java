package com.studyhub.infra.security;

import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.port.TokenBlacklistService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * 基于 Redis 的 Access Token 黑名单实现。
 * 默认失败关闭；仅显式开启 studyhub.redis.fail-open 时降级放行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisTokenBlacklistService implements TokenBlacklistService {

    private static final String KEY_PREFIX = "studyhub:auth:blacklist:";

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisSecurityProperties redisSecurityProperties;

    @Override
    public void blacklist(String jti, long ttlSeconds) {
        if (jti == null || jti.isBlank() || ttlSeconds <= 0) {
            return;
        }
        try {
            stringRedisTemplate.opsForValue().set(KEY_PREFIX + jti, "1", Duration.ofSeconds(ttlSeconds));
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable when blacklisting jti={}: {}", jti, ex.getMessage());
            if (!redisSecurityProperties.isFailOpen()) {
                throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "令牌撤销服务暂不可用，请稍后重试");
            }
        }
    }

    @Override
    public boolean isBlacklisted(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(stringRedisTemplate.hasKey(KEY_PREFIX + jti));
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable when checking blacklist jti={}: {}", jti, ex.getMessage());
            if (!redisSecurityProperties.isFailOpen()) {
                throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "认证服务暂不可用，请稍后重试");
            }
            return false;
        }
    }
}
