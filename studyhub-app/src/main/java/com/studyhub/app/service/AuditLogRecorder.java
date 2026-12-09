package com.studyhub.app.service;

import com.studyhub.app.dto.governance.AuditLogVO;
import com.studyhub.domain.port.AuditLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 管理端统一审计写入器，操作人由已认证身份确定。
 */
@Component
@RequiredArgsConstructor
public class AuditLogRecorder {

    private static final int MAX_AUDIT_DETAIL_LENGTH = 500;
    private static final int MAX_AUDIT_ITEMS = 100;
    private static final int MAX_AUDIT_DEPTH = 8;
    private static final Pattern SENSITIVE_TEXT = Pattern.compile(
            "(?i)(password|passwd|token|authorization|api[_-]?key|secret)(\\s*[:=]\\s*)([^\\s,;]+)");
    private static final Pattern BEARER_TOKEN = Pattern.compile("(?i)(Bearer\\s+)([A-Za-z0-9._~+/=-]+)");

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public void record(Long operatorId, String actionType, String target,
                       Object before, Object after, String detail, String clientIp) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (before != null) payload.put("before", sanitize(before, 0));
        if (after != null) payload.put("after", sanitize(after, 0));
        if (detail != null && !detail.isBlank()) payload.put("detail", sanitize(detail, 0));
        String serialized;
        try {
            serialized = objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            serialized = detail == null ? "{}" : sanitize(detail, 0).toString();
        }
        auditLogRepository.insert(com.studyhub.domain.model.SysAuditLog.builder()
                .id("aud-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14))
                .operatorId(operatorId)
                .actionType(actionType)
                .target(truncate(target, 255))
                .detail(truncate(serialized, MAX_AUDIT_DETAIL_LENGTH))
                .clientIp(clientIp == null ? "" : truncate(clientIp, 64))
                .createdAt(LocalDateTime.now())
                .build());
    }

    private Object sanitize(Object value, int depth) {
        if (depth > MAX_AUDIT_DEPTH) {
            return "[truncated]";
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sanitized = new LinkedHashMap<>();
            int index = 0;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (index++ >= MAX_AUDIT_ITEMS) {
                    sanitized.put("_truncated", true);
                    break;
                }
                String key = String.valueOf(entry.getKey());
                sanitized.put(key, isSensitiveKey(key) ? "***" : sanitize(entry.getValue(), depth + 1));
            }
            return sanitized;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> sanitized = new ArrayList<>();
            int index = 0;
            for (Object item : iterable) {
                if (index++ >= MAX_AUDIT_ITEMS) {
                    sanitized.add("[truncated]");
                    break;
                }
                sanitized.add(sanitize(item, depth + 1));
            }
            return sanitized;
        }
        if (value instanceof String text) {
            String redacted = BEARER_TOKEN.matcher(text).replaceAll("$1***");
            return SENSITIVE_TEXT.matcher(redacted).replaceAll("$1$2***");
        }
        return value;
    }

    private boolean isSensitiveKey(String key) {
        String normalized = key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return normalized.contains("password")
                || normalized.contains("passwd")
                || normalized.contains("token")
                || normalized.contains("authorization")
                || normalized.contains("apikey")
                || normalized.contains("secret");
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
