package com.studyhub.app.service;

import com.studyhub.domain.event.DocumentPublishedEvent;
import com.studyhub.domain.event.HonorActivityChangedEvent;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.DocumentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class HonorBadgeActivityListener {

    private final HonorBadgeProgressService progressService;
    private final DocumentRepository documentRepository;

    @Async("domainEventExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDocumentPublished(DocumentPublishedEvent event) {
        progressService.refresh(event.authorId());
    }

    @Async("domainEventExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onHonorActivityChanged(HonorActivityChangedEvent event) {
        Long userId = event.userId();
        if (userId == null && event.documentId() != null && !event.documentId().isBlank()) {
            userId = documentRepository.findById(event.documentId()).map(StudyDocument::getAuthorId).orElse(null);
        }
        progressService.refresh(userId, event.topicPinnedByAnotherUser());
    }
}
