package com.studyhub.infra.repository;

import com.studyhub.domain.enums.UploadStatus;
import com.studyhub.domain.model.UploadChunk;
import com.studyhub.domain.model.UploadSession;
import com.studyhub.domain.port.UploadRepository;
import com.studyhub.infra.mapper.UploadMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 上传会话与分片持久化实现。
 */
@Repository
@RequiredArgsConstructor
public class UploadRepositoryImpl implements UploadRepository {

    private final UploadMapper uploadMapper;

    @Override
    public Optional<UploadSession> findOwned(String uploadId, Long userId) {
        return Optional.ofNullable(uploadMapper.selectOwned(uploadId, userId));
    }

    @Override
    public Optional<UploadSession> findForUpdate(String uploadId, Long userId, boolean administrator) {
        return Optional.ofNullable(uploadMapper.selectForUpdate(uploadId, userId, administrator ? 1 : 0));
    }

    @Override
    public Optional<UploadSession> findByIdempotency(Long userId, String idempotencyKey) {
        return Optional.ofNullable(uploadMapper.selectByIdempotency(userId, idempotencyKey));
    }

    @Override
    public int insertIgnore(UploadSession session) {
        return uploadMapper.insertIgnore(session);
    }

    @Override
    public List<UploadChunk> findChunks(String uploadId, Long userId, String documentId) {
        return uploadMapper.selectChunks(uploadId, userId, documentId);
    }

    @Override
    public Optional<UploadChunk> findChunk(String uploadId, Integer chunkIndex, Long userId, String documentId) {
        return Optional.ofNullable(uploadMapper.selectChunk(uploadId, chunkIndex, userId, documentId));
    }

    @Override
    public int upsertChunk(UploadChunk chunk, Long userId, String documentId) {
        return uploadMapper.upsertChunk(chunk, userId, documentId);
    }

    @Override
    public int updateStatus(String uploadId, Long userId, String documentId, UploadStatus status, long expectedVersion) {
        return uploadMapper.updateStatus(uploadId, userId, documentId, status, expectedVersion);
    }

    @Override
    public int markCompleted(String uploadId, Long userId, String documentId, String attachmentId, long expectedVersion) {
        return uploadMapper.markCompleted(uploadId, userId, documentId, attachmentId, expectedVersion);
    }

    @Override
    public int deleteChunks(String uploadId, Long userId, String documentId) {
        return uploadMapper.deleteChunks(uploadId, userId, documentId);
    }

    @Override
    public List<UploadSession> findExpired(LocalDateTime now, int limit) {
        return uploadMapper.selectExpired(now, limit);
    }

    @Override
    public List<UploadSession> findTerminal(LocalDateTime cutoff, int limit) {
        return uploadMapper.selectTerminal(cutoff, limit);
    }

    @Override
    public int touchTerminalCleanupAttempt(String uploadId, LocalDateTime attemptedAt) {
        return uploadMapper.touchTerminalCleanupAttempt(uploadId, attemptedAt);
    }

    @Override
    public int expire(String uploadId, LocalDateTime now) {
        return uploadMapper.expire(uploadId, now);
    }

    @Override
    public Set<String> findAllUploadIds() {
        return uploadMapper.selectAllUploadIds();
    }

    @Override
    public int deleteOrphanChunks() {
        return uploadMapper.deleteOrphanChunks();
    }
}
