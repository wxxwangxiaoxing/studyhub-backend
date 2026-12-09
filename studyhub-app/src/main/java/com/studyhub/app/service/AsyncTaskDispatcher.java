package com.studyhub.app.service;

import com.studyhub.common.constant.RequestIdConstants;
import com.studyhub.domain.enums.AsyncTaskType;
import com.studyhub.domain.model.AsyncTask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 单实例内串行分发、多实例通过数据库 CAS 租约竞争的统一异步任务协调器。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AsyncTaskDispatcher {

    private final AsyncTaskService asyncTaskService;
    private final RagIndexCoordinator ragIndexCoordinator;
    private final HotNewsAgentService hotNewsAgentService;
    private final AiSummaryService aiSummaryService;

    @Scheduled(fixedDelay = 1000)
    public void dispatchDue() {
        for (AsyncTask task : asyncTaskService.claimDue(10)) {
            String previousRequestId = MDC.get(RequestIdConstants.MDC_KEY);
            if (!RequestIdConstants.isValid(previousRequestId)) {
                MDC.put(RequestIdConstants.MDC_KEY, task.getId());
            }
            try {
                switch (AsyncTaskType.valueOf(task.getType())) {
                    case RAG_REINDEX -> ragIndexCoordinator.executeReindex(task);
                    case RAG_REBUILD -> ragIndexCoordinator.executeRebuild(task);
                    case HOT_NEWS_AGENT -> hotNewsAgentService.executeTask(task);
                    case AI_SUMMARY -> aiSummaryService.executeTask(task);
                }
            } catch (RuntimeException ex) {
                log.warn("异步任务执行失败，jobId={}, type={}", task.getId(), task.getType(), ex);
                asyncTaskService.fail(task, "ASYNC_TASK_FAILED", ex.getMessage());
            } finally {
                if (previousRequestId == null) {
                    MDC.remove(RequestIdConstants.MDC_KEY);
                } else {
                    MDC.put(RequestIdConstants.MDC_KEY, previousRequestId);
                }
            }
        }
    }
}
