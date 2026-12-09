package com.studyhub.domain.port;

import com.studyhub.domain.model.AiSummary;

import java.util.Optional;

/**
 * AI 总结结果仓储端口。
 */
public interface AiSummaryRepository {

    int insertIgnore(AiSummary summary);

    int updateStaleResult(AiSummary summary);

    Optional<AiSummary> findByTargetAndVersion(String targetType, String targetId, String sourceVersion);

    Optional<AiSummary> findByTaskId(String taskId);

    Optional<AiSummary> findLatestSucceeded(String targetType, String targetId);
}
