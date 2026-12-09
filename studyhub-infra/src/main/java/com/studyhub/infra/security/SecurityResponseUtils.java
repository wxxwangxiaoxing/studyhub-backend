package com.studyhub.infra.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.common.api.Result;
import com.studyhub.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 安全过滤器与拦截器共用的 JSON 错误输出。
 */
final class SecurityResponseUtils {

    private SecurityResponseUtils() {
    }

    static void write(HttpServletResponse response,
                      ObjectMapper objectMapper,
                      ErrorCode errorCode,
                      String message,
                      Long retryAfterSeconds) throws IOException {
        response.setStatus(errorCode.getHttpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        if (retryAfterSeconds != null) {
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
        }
        objectMapper.writeValue(response.getWriter(), Result.fail(errorCode, message));
    }
}
