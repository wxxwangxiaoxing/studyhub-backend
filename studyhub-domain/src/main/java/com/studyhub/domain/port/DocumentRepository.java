package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.StudyDocument;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 知识库文档与互动仓储接口。
 */
public interface DocumentRepository {

    PageResult<StudyDocument> pageDocuments(String category,
                                            String keyword,
                                            Integer status,
                                            Long authorId,
                                            String sortColumn,
                                            boolean asc,
                                            PageQuery pageQuery);

    PageResult<StudyDocument> searchDocuments(String category, String keyword, List<RagIndexRepository.SyncedRevision> semanticMatches,
                                              String sortColumn, boolean asc, PageQuery pageQuery);

    Optional<StudyDocument> findById(String id);

    Optional<StudyDocument> findByIdForUpdate(String id);

    /** 只用于回收和治理操作，包含已移入回收站的文档。 */
    Optional<StudyDocument> findIncludingTrashedForUpdate(String id);

    void insert(StudyDocument document);

    void update(StudyDocument document);

    int updateAiSummaryIfCurrent(String id, long expectedVersion, String summary);

    void updateStatus(String id, int status);

    int updateStatusIfCurrent(String id, int expectedStatus, int status);

    void deleteById(String id);

    void deleteReactionsByDocId(String docId);

    void incrementViewCount(String id);

    void adjustCommentCount(String id, int delta);

    boolean hasReaction(String docId, Long userId, int reactionType);

    Set<String> findReactedDocIds(Long userId, List<String> docIds, int reactionType);

    void addLike(String docId, Long userId);

    void removeLike(String docId, Long userId);

    void addSave(String docId, Long userId);

    void removeSave(String docId, Long userId);
}
