package com.studyhub.infra.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Duration;

/**
 * AI 接口限流拦截器：在 Spring Security 认证后按用户执行。
 */
@RequiredArgsConstructor
public class AiRateLimitInterceptor implements HandlerInterceptor {

    private final RateLimitService rateLimitService;
    private final RateLimitProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!properties.isEnabled()) {
            return true;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return true;
        }

        String identity;
        if (authentication.getPrincipal() instanceof AuthenticatedUser user) {
            identity = "id:" + user.getUserId();
        } else {
            identity = "name:" + authentication.getName();
        }
        String bucketKey = JwtTokenProvider.sha256Hex("ai\n" + identity);
        RateLimitProperties.Ai ai = properties.getAi();
        try {
            RateLimitService.RateLimitDecision decision = rateLimitService.tryConsume(
                    bucketKey, ai.getLimit(), Duration.ofSeconds(ai.getWindowSeconds()));
            if (!decision.allowed()) {
                SecurityResponseUtils.write(response, objectMapper, ErrorCode.TOO_MANY_REQUESTS,
                        ErrorCode.TOO_MANY_REQUESTS.getMessage(), decision.retryAfterSeconds());
                return false;
            }
        } catch (BizException ex) {
            if (ex.getErrorCode() != ErrorCode.SERVICE_UNAVAILABLE) {
                throw ex;
            }
            SecurityResponseUtils.write(response, objectMapper, ex.getErrorCode(), ex.getMessage(), null);
            return false;
        }
        return true;
    }
}
