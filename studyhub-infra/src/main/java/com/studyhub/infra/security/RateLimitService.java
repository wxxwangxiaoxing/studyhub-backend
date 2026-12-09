package com.studyhub.infra.security;

import java.time.Duration;

/**
 * 分布式限流端口。
 */
public interface RateLimitService {

    RateLimitDecision tryConsume(String bucketKey, int limit, Duration window);

    record RateLimitDecision(boolean allowed, long retryAfterSeconds) {
    }
}
