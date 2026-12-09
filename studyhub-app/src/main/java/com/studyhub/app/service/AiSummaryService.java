package com.studyhub.app.service;

import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.ai.AiSummaryJobVO;
import com.studyhub.app.dto.ai.AiSummaryVO;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.domain.event.DocumentPublishedEvent;
import com.studyhub.domain.model.AsyncTask;

/**
 * 文档自动摘要与圈子讨论总结服务。
 */
public interface AiSummaryService {

    void createDocumentSummaryTask(DocumentPublishedEvent event);

    AsyncTaskAcceptedVO createSummary(AuthenticatedUser user, String targetType, String targetId,
                                      String idempotencyKey);

    AiSummaryJobVO getSummaryJob(AuthenticatedUser user, String jobId);

    AiSummaryVO getLatestCircleSummary(AuthenticatedUser user, String circleId);

    void executeTask(AsyncTask task);
}
