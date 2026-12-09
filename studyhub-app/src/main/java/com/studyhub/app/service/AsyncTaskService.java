package com.studyhub.app.service;

import com.studyhub.app.dto.admin.AsyncTaskVO;
import com.studyhub.domain.model.AsyncTask;

import java.util.List;
import java.util.Optional;

/**
 * 统一异步任务创建、幂等查询、租约领取与状态更新。
 */
public interface AsyncTaskService {

    AsyncTask create(String type, Long createdBy, String idempotencyKey,
                     String payloadJson, int maxAttempts);

    Optional<AsyncTask> findById(String jobId);

    AsyncTaskVO getTask(String jobId);

    List<AsyncTask> claimDue(int limit);

    void updateProgress(AsyncTask task, int progress);

    void succeed(AsyncTask task, Object result);

    void fail(AsyncTask task, String errorCode, String errorMessage);
}
