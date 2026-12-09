package com.studyhub.app.util;

import com.studyhub.infra.security.ClientAddress;
import jakarta.servlet.http.HttpServletRequest;

/**
 * HTTP 请求解析工具。
 */
public final class HttpServletRequestUtils {

    private HttpServletRequestUtils() {
    }

    /**
     * 使用与认证限流相同的 Servlet 连接地址记录操作来源。
     */
    public static String resolveClientIp(HttpServletRequest request) {
        return ClientAddress.resolve(request);
    }
}
