package com.studyhub.common.exception;

import lombok.Getter;

/**
 * 标准业务与 HTTP 错误码。
 */
@Getter
public enum ErrorCode {

    SUCCESS(200, "OK", "操作成功"),
    BAD_REQUEST(400, "BAD_REQUEST", "请求参数错误"),
    UNAUTHORIZED(401, "UNAUTHORIZED", "请先登录"),
    FORBIDDEN(403, "FORBIDDEN", "权限不足"),
    NOT_FOUND(404, "NOT_FOUND", "资源不存在"),
    GONE(410, "GONE", "上传会话已过期或已取消"),
    METHOD_NOT_ALLOWED(405, "METHOD_NOT_ALLOWED", "请求方法不支持"),
    CONFLICT(409, "CONFLICT", "资源状态冲突"),
    PAYLOAD_TOO_LARGE(413, "PAYLOAD_TOO_LARGE", "上传内容超过大小限制"),
    TOO_MANY_REQUESTS(429, "TOO_MANY_REQUESTS", "请求过于频繁，请稍后重试"),
    SERVICE_UNAVAILABLE(503, "SERVICE_UNAVAILABLE", "安全依赖服务暂不可用"),
    INTERNAL_ERROR(500, "INTERNAL_ERROR", "服务内部错误");

    private final int httpStatus;
    private final String code;
    private final String message;

    ErrorCode(int httpStatus, String code, String message) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.message = message;
    }
}
