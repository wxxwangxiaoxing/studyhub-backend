package com.studyhub.infra.mapper;

import com.studyhub.domain.enums.UploadStatus;
import com.studyhub.domain.model.UploadChunk;
import com.studyhub.domain.model.UploadSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 上传会话与分片 MyBatis Mapper。
 */
@Mapper
public interface UploadMapper {

    UploadSession selectOwned(@Param("uploadId") String uploadId, @Param("userId") Long userId);

    UploadSession selectForUpdate(@Param("uploadId") String uploadId, @Param("userId") Long userId,
                                  @Param("administrator") int administrator);

    UploadSession selectByIdempotency(@Param("userId") Long userId,
                                      @Param("idempotencyKey") String idempotencyKey);

    int insertIgnore(UploadSession session);

    List<UploadChunk> selectChunks(@Param("uploadId") String uploadId, @Param("userId") Long userId,
                                   @Param("documentId") String documentId);

    UploadChunk selectChunk(@Param("uploadId") String uploadId, @Param("chunkIndex") Integer chunkIndex,
                            @Param("userId") Long userId, @Param("documentId") String documentId);

    int upsertChunk(@Param("chunk") UploadChunk chunk, @Param("userId") Long userId,
                    @Param("documentId") String documentId);

    int updateStatus(@Param("uploadId") String uploadId, @Param("userId") Long userId,
                     @Param("documentId") String documentId, @Param("status") UploadStatus status,
                     @Param("expectedVersion") long expectedVersion);

    int markCompleted(@Param("uploadId") String uploadId, @Param("userId") Long userId,
                      @Param("documentId") String documentId, @Param("attachmentId") String attachmentId,
                      @Param("expectedVersion") long expectedVersion);

    int deleteChunks(@Param("uploadId") String uploadId, @Param("userId") Long userId,
                     @Param("documentId") String documentId);

    List<UploadSession> selectExpired(@Param("now") LocalDateTime now, @Param("limit") int limit);

    List<UploadSession> selectTerminal(@Param("cutoff") LocalDateTime cutoff, @Param("limit") int limit);

    int touchTerminalCleanupAttempt(@Param("uploadId") String uploadId, @Param("attemptedAt") LocalDateTime attemptedAt);

    int expire(@Param("uploadId") String uploadId, @Param("now") LocalDateTime now);

    Set<String> selectAllUploadIds();

    int deleteOrphanChunks();
}
