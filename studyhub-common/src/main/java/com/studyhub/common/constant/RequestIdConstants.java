package com.studyhub.common.constant;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 跨 Java HTTP、MDC 与 Python 服务共享的链路标识约束。
 */
public final class RequestIdConstants {

    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";
    public static final int MAX_LENGTH = 64;
    public static final Pattern VALID_PATTERN = Pattern.compile("[A-Za-z0-9._-]{1," + MAX_LENGTH + "}");

    private RequestIdConstants() {
    }

    public static boolean isValid(String value) {
        return value != null && VALID_PATTERN.matcher(value).matches();
    }

    public static String normalizeOrGenerate(String value) {
        return isValid(value) ? value : UUID.randomUUID().toString();
    }
}
