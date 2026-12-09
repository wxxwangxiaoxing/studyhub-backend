package com.studyhub.app.security;

import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.infra.security.RateLimitService;
import com.studyhub.infra.security.RedisRateLimitService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings({"rawtypes", "unchecked"})
class RedisRateLimitServiceTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    private RedisRateLimitService service;
    private SimpleMeterRegistry meterRegistry;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        service = new RedisRateLimitService(stringRedisTemplate, meterRegistry);
    }

    @Test
    void allowsRequestsWithinFixedWindowLimit() {
        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(), any(Object.class)))
                .thenReturn(List.of(1L, 60L));

        RateLimitService.RateLimitDecision decision = service.tryConsume(
                "bucket", 10, Duration.ofSeconds(60));

        assertTrue(decision.allowed());
        assertEquals(0, decision.retryAfterSeconds());
    }

    @Test
    void rejectsRequestsOverLimitWithRedisTtl() {
        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(), any(Object.class)))
                .thenReturn(List.of(11L, 37L));

        RateLimitService.RateLimitDecision decision = service.tryConsume(
                "bucket", 10, Duration.ofSeconds(60));

        assertFalse(decision.allowed());
        assertEquals(37, decision.retryAfterSeconds());
        assertEquals(1, meterRegistry.get("studyhub.rate_limit.rejected.total").counter().count());
    }

    @Test
    void failsClosedWhenRedisIsUnavailable() {
        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(), any(Object.class)))
                .thenThrow(new DataAccessResourceFailureException("Redis unavailable"));

        BizException exception = assertThrows(BizException.class, () -> service.tryConsume(
                "bucket", 10, Duration.ofSeconds(60)));

        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, exception.getErrorCode());
    }
}
