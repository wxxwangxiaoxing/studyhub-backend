package com.studyhub.app.service;

import com.studyhub.domain.model.UploadSession;
import com.studyhub.domain.port.StorageService;
import com.studyhub.domain.port.UploadRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 上传会话过期、终态与孤儿分片清理。日志仅记录数量和上传标识，不记录文件名或用户信息。
 */
@Service
@Slf4j
public class UploadSessionCleanupService {

    private static final int BATCH_SIZE = 200;
    private static final int TERMINAL_RETRY_MINUTES = 5;

    private final TransactionTemplate transactionTemplate;
    private final UploadRepository uploadRepository;
    private final StorageService storageService;

    public UploadSessionCleanupService(PlatformTransactionManager transactionManager,
                                       UploadRepository uploadRepository,
                                       StorageService storageService) {
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.uploadRepository = uploadRepository;
        this.storageService = storageService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void cleanupOnStartup() {
        runCleanup();
    }

    @Scheduled(fixedDelayString = "${studyhub.upload.cleanup-ms:3600000}",
            initialDelayString = "${studyhub.upload.cleanup-ms:3600000}")
    public void scheduledCleanup() {
        runCleanup();
    }

    public int cleanupExpiredSessions() {
        Integer count = transactionTemplate.execute(status -> {
            int expired = 0;
            for (UploadSession session : uploadRepository.findExpired(LocalDateTime.now(), BATCH_SIZE)) {
                if (uploadRepository.expire(session.getUploadId(), LocalDateTime.now()) > 0) {
                    uploadRepository.deleteChunks(session.getUploadId(), session.getUserId(), session.getDocumentId());
                    cleanupUploadAfterCommit(session.getUploadId());
                    expired++;
                }
            }
            return expired;
        });
        return count == null ? 0 : count;
    }

    public int cleanupTerminalSessions() {
        Integer count = transactionTemplate.execute(status -> {
            int cleaned = 0;
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime cutoff = now.minusMinutes(TERMINAL_RETRY_MINUTES);
            for (UploadSession session : uploadRepository.findTerminal(cutoff, BATCH_SIZE)) {
                uploadRepository.deleteChunks(session.getUploadId(), session.getUserId(), session.getDocumentId());
                uploadRepository.touchTerminalCleanupAttempt(session.getUploadId(), now);
                cleanupUploadAfterCommit(session.getUploadId());
                cleaned++;
            }
            return cleaned;
        });
        return count == null ? 0 : count;
    }

    public int cleanupOrphanChunks() {
        Set<String> knownUploadIds = uploadRepository.findAllUploadIds();
        int removed = 0;
        for (String uploadId : storageService.listUploadIds()) {
            if (!knownUploadIds.contains(uploadId)) {
                storageService.cleanupUpload(uploadId);
                removed++;
            }
        }
        uploadRepository.deleteOrphanChunks();
        storageService.cleanupTemporaryObjects();
        return removed;
    }

    private void runCleanup() {
        try {
            int expired = cleanupExpiredSessions();
            int terminal = cleanupTerminalSessions();
            int orphan = cleanupOrphanChunks();
            log.info("上传清理完成：expired={}, terminal={}, orphan={}", expired, terminal, orphan);
        } catch (RuntimeException ex) {
            log.warn("上传清理执行失败，错误类型={}", ex.getClass().getSimpleName());
        }
    }

    private void cleanupUploadAfterCommit(String uploadId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cleanupUpload(uploadId);
                }
            });
        }
    }

    private void cleanupUpload(String uploadId) {
        try {
            storageService.cleanupUpload(uploadId);
        } catch (RuntimeException ex) {
            log.warn("清理上传目录失败，uploadId={}, error={}", uploadId, ex.getClass().getSimpleName());
        }
    }
}
