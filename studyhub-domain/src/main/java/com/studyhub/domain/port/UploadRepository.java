package com.studyhub.domain.port;

import com.studyhub.domain.enums.UploadStatus;
import com.studyhub.domain.model.UploadChunk;
import com.studyhub.domain.model.UploadSession;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 分片上传持久化端口。面向业务的查询均按用户和文档归属进行约束。
 */
public interface UploadRepository {

    Optional<UploadSession> findOwned(String uploadId, Long userId);

    Optional<UploadSession> findForUpdate(String uploadId, Long userId, boolean administrator);

    Optional<UploadSession> findByIdempotency(Long userId, String idempotencyKey);

    int insertIgnore(UploadSession session);

    List<UploadChunk> findChunks(String uploadId, Long userId, String documentId);

    Optional<UploadChunk> findChunk(String uploadId, Integer chunkIndex, Long userId, String documentId);

    int upsertChunk(UploadChunk chunk, Long userId, String documentId);

    int updateStatus(String uploadId, Long userId, String documentId, UploadStatus status, long expectedVersion);

    int markCompleted(String uploadId, Long userId, String documentId, String attachmentId, long expectedVersion);

    int deleteChunks(String uploadId, Long userId, String documentId);

    List<UploadSession> findExpired(LocalDateTime now, int limit);

    List<UploadSession> findTerminal(LocalDateTime cutoff, int limit);

    int touchTerminalCleanupAttempt(String uploadId, LocalDateTime attemptedAt);

    int expire(String uploadId, LocalDateTime now);

    Set<String> findAllUploadIds();

    int deleteOrphanChunks();
}
