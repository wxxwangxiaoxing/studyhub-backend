package com.studyhub.app.util;

import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;

import java.net.URI;
import java.util.Set;

/**
 * 业务输入 URL 白名单校验，拒绝脚本协议、协议相对地址与带用户信息的地址。
 */
public final class UrlPolicy {

    private static final Set<String> HTTP_SCHEMES = Set.of("http", "https");

    private UrlPolicy() {
    }

    public static String requireHttpUrl(String value, String message) {
        String normalized = normalize(value);
        if (normalized.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, message);
        }
        URI uri = parse(normalized, message);
        if (!HTTP_SCHEMES.contains(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new BizException(ErrorCode.BAD_REQUEST, message);
        }
        return normalized;
    }

    public static String requireWebUrl(String value, boolean allowRelative, String message) {
        String normalized = normalize(value);
        if (normalized.isEmpty()) {
            return "";
        }
        if (allowRelative && normalized.startsWith("/")) {
            if (normalized.startsWith("//") || normalized.contains("\\") || normalized.indexOf('\\') >= 0) {
                throw new BizException(ErrorCode.BAD_REQUEST, message);
            }
            return normalized;
        }
        return requireHttpUrl(normalized, message);
    }

    private static URI parse(String value, String message) {
        try {
            URI uri = URI.create(value);
            if (uri.getScheme() == null || uri.getHost() == null) {
                throw new IllegalArgumentException();
            }
            return uri;
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, message);
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }
}
