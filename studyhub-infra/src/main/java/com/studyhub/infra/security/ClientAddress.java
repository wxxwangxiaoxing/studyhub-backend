package com.studyhub.infra.security;

import jakarta.servlet.http.HttpServletRequest;

/** 认证限流与审计共用的请求来源。 */
public final class ClientAddress {
    private ClientAddress() {
    }

    /** 从 Servlet 容器读取连接地址。可信代理的地址解析由部署层负责。 */
    public static String resolve(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        return address == null ? "" : address;
    }
}
