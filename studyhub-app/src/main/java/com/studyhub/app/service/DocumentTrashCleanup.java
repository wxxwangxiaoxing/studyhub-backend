package com.studyhub.app.service;

import com.studyhub.domain.port.DocumentTrashRepository;
import com.studyhub.domain.port.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 文档清理与附件文件删除分开提交，故障时仍可继续重试。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentTrashCleanup {
    private final DocumentTrashRepository trash;
    private final DocumentTrashService documents;
    private final StorageService storage;

    @Scheduled(fixedDelayString = "${studyhub.trash.cleanup-ms:60000}", initialDelayString = "${studyhub.trash.cleanup-ms:60000}")
    public void run() {
        for (String id : trash.findPurgeDue(50)) {
            try {
                documents.purgeDue(id);
            } catch (RuntimeException ex) {
                log.warn("回收站文档清理失败，将重试，docId={}", id, ex);
            }
        }
        for (DocumentTrashRepository.PendingObject object : trash.dueObjects(100)) {
            try {
                storage.delete(object.objectKey());
                trash.acknowledgeObject(object.objectKey());
            } catch (RuntimeException ex) {
                int delay = Math.min(3600, 60 << Math.min(6, object.attempts()));
                trash.retryObject(object, delay);
                log.warn("回收站附件清理失败，将重试，objectKey={}", object.objectKey(), ex);
            }
        }
    }
}
