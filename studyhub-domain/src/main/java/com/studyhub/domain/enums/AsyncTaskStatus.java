package com.studyhub.domain.enums;

/**
 * 统一异步任务生命周期。
 */
public enum AsyncTaskStatus {
    PENDING,
    RUNNING,
    SUCCEEDED,
    FAILED,
    DEAD
}
