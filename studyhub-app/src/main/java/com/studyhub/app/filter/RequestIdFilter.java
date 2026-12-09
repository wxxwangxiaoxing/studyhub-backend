package com.studyhub.app.filter;

import com.studyhub.common.constant.RequestIdConstants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 为每次请求建立链路上下文，并在响应中回传统一的 X-Request-Id。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String requestId = RequestIdConstants.normalizeOrGenerate(request.getHeader(RequestIdConstants.HEADER));
        String previous = MDC.get(RequestIdConstants.MDC_KEY);
        MDC.put(RequestIdConstants.MDC_KEY, requestId);
        response.setHeader(RequestIdConstants.HEADER, requestId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            if (previous == null) {
                MDC.remove(RequestIdConstants.MDC_KEY);
            } else {
                MDC.put(RequestIdConstants.MDC_KEY, previous);
            }
        }
    }
}
