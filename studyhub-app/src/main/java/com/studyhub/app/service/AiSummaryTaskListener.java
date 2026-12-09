package com.studyhub.app.service;

import com.studyhub.domain.event.DocumentPublishedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 文档发布事务提交后创建 AI 摘要任务。
 */
@Component
@RequiredArgsConstructor
public class AiSummaryTaskListener {

    private final AiSummaryService aiSummaryService;

    @Async("domainEventExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDocumentPublished(DocumentPublishedEvent event) {
        aiSummaryService.createDocumentSummaryTask(event);
    }
}
