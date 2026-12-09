package com.studyhub.infra.security;

import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.List;

/**
 * 基于 Redis Lua 的原子固定窗口限流。
 * Redis 不可用时失败关闭，避免生产环境静默失去限流保护。
 */
@Slf4j
@Service
public class RedisRateLimitService implements RateLimitService {

    private static final String KEY_PREFIX = "studyhub:rate-limit:";
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static final DefaultRedisScript<List> FIXED_WINDOW_SCRIPT = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
            end
            local ttl = redis.call('TTL', KEYS[1])
            return {count, ttl}
            """, List.class);

    private final StringRedisTemplate stringRedisTemplate;
    private final MeterRegistry meterRegistry;

    @Autowired
    public RedisRateLimitService(StringRedisTemplate stringRedisTemplate, MeterRegistry meterRegistry) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.meterRegistry = meterRegistry;
    }

    public RedisRateLimitService(StringRedisTemplate stringRedisTemplate) {
        this(stringRedisTemplate, new SimpleMeterRegistry());
    }

    @Override
    public RateLimitDecision tryConsume(String bucketKey, int limit, Duration window) {
        if (bucketKey == null || bucketKey.isBlank()) {
            throw new IllegalArgumentException("限流 bucketKey 不能为空");
        }
        if (limit <= 0 || window == null || window.getSeconds() <= 0) {
            throw new IllegalArgumentException("限流阈值与窗口必须大于 0");
        }
        try {
            List<?> result = stringRedisTemplate.execute(
                    FIXED_WINDOW_SCRIPT,
                    Collections.singletonList(KEY_PREFIX + bucketKey),
                    Long.toString(window.getSeconds())
            );
            if (result == null || result.size() < 2) {
                throw new IllegalStateException("Redis 限流脚本返回结果异常");
            }
            long count = ((Number) result.get(0)).longValue();
            long ttl = ((Number) result.get(1)).longValue();
            if (count <= limit) {
                return new RateLimitDecision(true, 0);
            }
            long retryAfter = ttl > 0 ? ttl : window.getSeconds();
            Counter.builder("studyhub.rate_limit.rejected.total")
                    .description("限流拒绝请求数量")
                    .register(meterRegistry)
                    .increment();
            return new RateLimitDecision(false, Math.max(1, retryAfter));
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable while rate limiting bucket={}: {}", bucketKey, ex.getMessage());
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "限流服务暂不可用，请稍后重试");
        }
    }
}
