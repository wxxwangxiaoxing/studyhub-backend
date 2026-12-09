package com.studyhub.domain.port;

import java.util.List;
import java.util.Optional;

public interface RagIndexRepository {

    void enqueue(String documentId);

    void enqueue(String documentId, long revision);

    void enqueueDeletion(String documentId, long revision);

    List<RagTask> claimDue(int limit);

    Optional<RagTask> claimDocument(String documentId);

    Optional<RagTask> pending(String documentId);

    boolean markSynced(String documentId, long revision, String claimToken);

    boolean markDeleted(String documentId, long revision, String claimToken);

    void postpone(String documentId, long revision, String claimToken,
                  int delaySeconds, String lastError);

    boolean isSynced(String documentId, long revision);

    List<SyncedRevision> publicRevisions(List<String> documentIds);

    List<String> allKnownDocumentIds(String afterId, int limit);

    record RagTask(String documentId, long revision, int retries, boolean published,
                   String title, String category, String content, String claimToken) {
    }

    record SyncedRevision(String documentId, long revision) {
    }
}
