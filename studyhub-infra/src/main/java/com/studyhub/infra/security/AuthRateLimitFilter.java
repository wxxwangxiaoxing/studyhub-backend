package com.studyhub.infra.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

/**
 * 认证接口限流过滤器：在 Spring Security 认证前按 IP + 账号执行。
 */
@RequiredArgsConstructor
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final Set<String> RATE_LIMITED_PATHS = Set.of(
            "/api/v1/auth/login",
            "/api/v1/auth/register",
            "/api/v1/auth/refresh"
    );
    private static final long MAX_ACCOUNT_BODY_BYTES = 16 * 1024;

    private final RateLimitService rateLimitService;
    private final JwtTokenProvider jwtTokenProvider;
    private final RateLimitProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (!properties.isEnabled()
                || !"POST".equalsIgnoreCase(request.getMethod())
                || !RATE_LIMITED_PATHS.contains(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        HttpServletRequest downstreamRequest = request;
        byte[] body = new byte[0];
        if (request.getContentLengthLong() <= MAX_ACCOUNT_BODY_BYTES) {
            body = request.getInputStream().readAllBytes();
            downstreamRequest = new CachedBodyHttpServletRequest(request, body);
        }

        String operation = path.substring(path.lastIndexOf('/') + 1);
        String account = resolveAccount(operation, body, request);
        String clientIp = ClientAddress.resolve(request);
        String bucketKey = JwtTokenProvider.sha256Hex(operation + "\n" + clientIp + "\n" + account);
        RateLimitProperties.Auth auth = properties.getAuth();
        int limit = switch (operation) {
            case "login" -> auth.getLoginLimit();
            case "register" -> auth.getRegisterLimit();
            case "refresh" -> auth.getRefreshLimit();
            default -> throw new IllegalStateException("未配置的认证限流路径: " + operation);
        };

        try {
            RateLimitService.RateLimitDecision decision = rateLimitService.tryConsume(
                    bucketKey, limit, Duration.ofSeconds(auth.getWindowSeconds()));
            if (!decision.allowed()) {
                SecurityResponseUtils.write(response, objectMapper, ErrorCode.TOO_MANY_REQUESTS,
                        ErrorCode.TOO_MANY_REQUESTS.getMessage(), decision.retryAfterSeconds());
                return;
            }
        } catch (BizException ex) {
            if (ex.getErrorCode() != ErrorCode.SERVICE_UNAVAILABLE) {
                throw ex;
            }
            SecurityResponseUtils.write(response, objectMapper, ex.getErrorCode(), ex.getMessage(), null);
            return;
        }
        filterChain.doFilter(downstreamRequest, response);
    }

    private String resolveAccount(String operation, byte[] body, HttpServletRequest request) {
        JsonNode root = null;
        if (body.length > 0) {
            try {
                root = objectMapper.readTree(body);
            } catch (IOException ignored) {
                // 格式错误仍按匿名账号限流，后续由参数校验返回 400。
            }
        }
        if ("login".equals(operation)) {
            return normalize(text(root, "account"));
        }
        if ("register".equals(operation)) {
            String username = text(root, "username");
            if (username != null && !username.isBlank()) {
                return normalize(username);
            }
            return normalize(text(root, "email"));
        }
        String refreshToken = text(root, "refreshToken");
        if (refreshToken == null || refreshToken.isBlank()) {
            refreshToken = readRefreshCookie(request);
        }
        if (refreshToken == null || refreshToken.isBlank()) {
            return "missing-refresh";
        }
        try {
            String username = jwtTokenProvider.parseToken(refreshToken.trim()).username();
            if (username != null && !username.isBlank()) {
                return normalize(username);
            }
        } catch (JwtException | IllegalArgumentException ignored) {
            // 无法识别账号的刷新请求共享同一 IP 匿名桶，避免轮换伪造令牌绕过。
        }
        return "invalid-refresh";
    }

    private static String text(JsonNode root, String field) {
        if (root == null) {
            return null;
        }
        JsonNode value = root.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String normalize(String value) {
        if (value == null) {
            return "anonymous";
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (normalized.isBlank()) {
            return "anonymous";
        }
        return normalized.length() > 256 ? normalized.substring(0, 256) : normalized;
    }

    private static String readRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if ("studyhub_refresh_token".equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private static final class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        private CachedBodyHttpServletRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener readListener) {
                    if (readListener == null) {
                        throw new IllegalArgumentException("ReadListener 不能为空");
                    }
                    try {
                        if (isFinished()) {
                            readListener.onAllDataRead();
                        } else {
                            readListener.onDataAvailable();
                        }
                    } catch (IOException ex) {
                        readListener.onError(ex);
                    }
                }

                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public int read(byte[] bytes, int offset, int length) {
                    return input.read(bytes, offset, length);
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            Charset charset = getCharacterEncoding() == null
                    ? StandardCharsets.UTF_8 : Charset.forName(getCharacterEncoding());
            return new BufferedReader(new InputStreamReader(getInputStream(), charset));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }
}
