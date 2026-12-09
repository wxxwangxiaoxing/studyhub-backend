package com.studyhub.app.security;

import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.infra.security.RedisSecurityProperties;
import com.studyhub.infra.security.RedisTokenBlacklistService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisTokenBlacklistServiceTest {

    private static final String KEY = "studyhub:auth:blacklist:jti-1";

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private RedisSecurityProperties properties;
    private RedisTokenBlacklistService service;

    @BeforeEach
    void setUp() {
        properties = new RedisSecurityProperties();
        service = new RedisTokenBlacklistService(stringRedisTemplate, properties);
    }

    @Test
    void readsAndWritesBlacklistNormally() {
        when(stringRedisTemplate.hasKey(KEY)).thenReturn(Boolean.TRUE);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);

        assertTrue(service.isBlacklisted("jti-1"));
        service.blacklist("jti-1", 300);

        verify(valueOperations).set(eq(KEY), eq("1"), eq(Duration.ofSeconds(300)));
    }

    @Test
    void blacklistReadFailsClosedByDefault() {
        when(stringRedisTemplate.hasKey(KEY))
                .thenThrow(new DataAccessResourceFailureException("Redis unavailable"));

        BizException exception = assertThrows(BizException.class, () -> service.isBlacklisted("jti-1"));

        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, exception.getErrorCode());
    }

    @Test
    void blacklistWriteFailsClosedByDefault() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        doThrow(new DataAccessResourceFailureException("Redis unavailable"))
                .when(valueOperations).set(eq(KEY), eq("1"), any(Duration.class));

        BizException exception = assertThrows(BizException.class,
                () -> service.blacklist("jti-1", 300));

        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, exception.getErrorCode());
    }

    @Test
    void explicitFailOpenAllowsDevelopmentDegradation() {
        properties.setFailOpen(true);
        when(stringRedisTemplate.hasKey(KEY))
                .thenThrow(new DataAccessResourceFailureException("Redis unavailable"));
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        doThrow(new DataAccessResourceFailureException("Redis unavailable"))
                .when(valueOperations).set(eq(KEY), eq("1"), any(Duration.class));

        assertFalse(service.isBlacklisted("jti-1"));
        service.blacklist("jti-1", 300);
    }
}
