package com.studyhub.domain.port;

import com.studyhub.domain.model.AsyncTask;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 统一异步任务仓储端口。
 */
public interface AsyncTaskRepository {

    int insertIgnore(AsyncTask task);

    Optional<AsyncTask> findById(String id);

    Optional<AsyncTask> findByCreatorTypeAndIdempotencyKey(Long createdBy, String type, String idempotencyKey);

    List<String> selectDueIds(int limit);

    int claim(String id, String claimToken, int leaseSeconds);

    Optional<AsyncTask> findClaimed(String id, String claimToken);

    int updateProgress(String id, String claimToken, int progress);

    int succeed(String id, String claimToken, String resultJson);

    int fail(String id, String claimToken, int retryDelaySeconds,
             String errorCode, String errorMessage);

    Map<String, Integer> countByStatus();
}
