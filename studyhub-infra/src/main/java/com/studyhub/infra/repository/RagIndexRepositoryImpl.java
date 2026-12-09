package com.studyhub.infra.repository;

import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.RagIndexRepository;
import com.studyhub.domain.port.RagIndexRepository.RagTask;
import com.studyhub.infra.mapper.RagIndexMapper;
import com.studyhub.infra.mapper.StudyDocumentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class RagIndexRepositoryImpl implements RagIndexRepository {

    private static final int LEASE_SECONDS = 300;

    private final RagIndexMapper mapper;
    private final StudyDocumentMapper documents;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void enqueue(String documentId) {
        StudyDocument document = documents.selectIncludingTrashedForUpdate(documentId);
        if (document != null) {
            mapper.clearDocumentIndexed(documentId);
            mapper.enqueue(documentId, document.getVersion() == null ? 1L : document.getVersion());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void enqueue(String documentId, long revision) {
        mapper.clearDocumentIndexed(documentId);
        mapper.enqueue(documentId, revision);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void enqueueDeletion(String documentId, long revision) {
        mapper.clearDocumentIndexed(documentId);
        mapper.enqueueDeletion(documentId, revision);
    }

    @Override
    public List<RagTask> claimDue(int limit) {
        List<RagTask> claimed = new ArrayList<>();
        for (RagTask candidate : mapper.selectDueCandidates(Math.max(1, limit))) {
            String token = UUID.randomUUID().toString().replace("-", "");
            if (mapper.claim(candidate.documentId(), candidate.revision(), token, LEASE_SECONDS) == 1) {
                Optional.ofNullable(mapper.selectClaimed(candidate.documentId(), token)).ifPresent(claimed::add);
            }
        }
        return claimed;
    }

    @Override
    public Optional<RagTask> claimDocument(String documentId) {
        RagTask candidate = mapper.selectPending(documentId);
        if (candidate == null) {
            return Optional.empty();
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        if (mapper.claim(candidate.documentId(), candidate.revision(), token, LEASE_SECONDS) != 1) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectClaimed(candidate.documentId(), token));
    }

    @Override
    public Optional<RagTask> pending(String documentId) {
        return Optional.ofNullable(mapper.selectPending(documentId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean markSynced(String documentId, long revision, String claimToken) {
        if (mapper.markSynced(documentId, revision, claimToken) == 0) {
            // 重复确认或已有更新版本待处理均视为幂等成功，不再对旧任务退避重试。
            return true;
        }
        mapper.setDocumentIndexed(documentId, revision);
        return true;
    }

    @Override
    public boolean markDeleted(String documentId, long revision, String claimToken) {
        int deleted = mapper.markDeleted(documentId, revision, claimToken);
        // 旧 worker 的迟到确认不影响更新后的删除任务。
        return deleted >= 0;
    }

    @Override
    public void postpone(String documentId, long revision, String claimToken,
                         int delaySeconds, String lastError) {
        mapper.postpone(documentId, revision, claimToken, delaySeconds, lastError);
    }

    @Override
    public boolean isSynced(String documentId, long revision) {
        return mapper.countSynced(documentId, revision) > 0;
    }

    @Override
    public List<SyncedRevision> publicRevisions(List<String> documentIds) {
        return documentIds.isEmpty() ? List.of() : mapper.selectPublicRevisions(documentIds);
    }

    @Override
    public List<String> allKnownDocumentIds(String afterId, int limit) {
        return mapper.selectKnownDocumentIds(afterId, limit);
    }
}
