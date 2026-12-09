package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.enums.ReactionType;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.RagIndexRepository;
import com.studyhub.domain.port.RagIndexRepository.SyncedRevision;
import com.studyhub.infra.mapper.DocReactionMapper;
import com.studyhub.infra.mapper.StudyDocumentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
@RequiredArgsConstructor
public class DocumentRepositoryImpl implements DocumentRepository {

    private final StudyDocumentMapper studyDocumentMapper;
    private final DocReactionMapper docReactionMapper;
    private final RagIndexRepository ragIndexRepository;

    @Override
    public PageResult<StudyDocument> pageDocuments(String category,
                                                   String keyword,
                                                   Integer status,
                                                   Long authorId,
                                                   String sortColumn,
                                                   boolean asc,
                                                   PageQuery pageQuery) {
        return page(category, keyword, status, authorId, List.of(), sortColumn, asc, pageQuery);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<StudyDocument> searchDocuments(String category, String keyword, List<SyncedRevision> semanticMatches,
                                                     String sortColumn, boolean asc, PageQuery pageQuery) {
        return page(category, keyword, DocStatus.PUBLISHED.getCode(), null, semanticMatches, sortColumn, asc, pageQuery);
    }

    private PageResult<StudyDocument> page(String category, String keyword, Integer status, Long authorId,
                                           List<SyncedRevision> semanticMatches, String sortColumn, boolean asc, PageQuery pageQuery) {
        int page = pageQuery.clampPage();
        int size = pageQuery.clampSize();
        String literal = keyword == null ? null : keyword.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        long total = studyDocumentMapper.countDocuments(category, literal, status, authorId, semanticMatches);
        if (total == 0) {
            return PageResult.of(Collections.emptyList(), 0L, page, size);
        }
        List<StudyDocument> items = studyDocumentMapper.selectDocuments(
                category, literal, status, authorId, semanticMatches, sortColumn, asc, pageQuery.getOffset(), size);
        return PageResult.of(items, total, page, size);
    }

    @Override
    public Optional<StudyDocument> findById(String id) {
        return Optional.ofNullable(studyDocumentMapper.selectById(id));
    }

    @Override
    public Optional<StudyDocument> findByIdForUpdate(String id) {
        return Optional.ofNullable(studyDocumentMapper.selectByIdForUpdate(id));
    }

    @Override
    public Optional<StudyDocument> findIncludingTrashedForUpdate(String id) {
        return Optional.ofNullable(studyDocumentMapper.selectIncludingTrashedForUpdate(id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void insert(StudyDocument document) {
        studyDocumentMapper.insert(document);
        if (Integer.valueOf(DocStatus.PUBLISHED.getCode()).equals(document.getStatus())) {
            ragIndexRepository.enqueue(document.getId());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(StudyDocument document) {
        studyDocumentMapper.update(document);
        ragIndexRepository.enqueue(document.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateAiSummaryIfCurrent(String id, long expectedVersion, String summary) {
        return studyDocumentMapper.updateAiSummaryIfCurrent(id, expectedVersion, summary);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(String id, int status) {
        studyDocumentMapper.updateStatus(id, status);
        ragIndexRepository.enqueue(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateStatusIfCurrent(String id, int expectedStatus, int status) {
        int updated = studyDocumentMapper.updateStatusIfCurrent(id, expectedStatus, status);
        if (updated > 0) {
            ragIndexRepository.enqueue(id);
        }
        return updated;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteById(String id) {
        StudyDocument document = studyDocumentMapper.selectIncludingTrashedForUpdate(id);
        if (document != null) {
            long nextRevision = (document.getVersion() == null ? 1L : document.getVersion()) + 1;
            ragIndexRepository.enqueueDeletion(id, nextRevision);
        }
        studyDocumentMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteReactionsByDocId(String docId) {
        docReactionMapper.deleteByDocId(docId);
    }

    @Override
    public void incrementViewCount(String id) {
        studyDocumentMapper.incrementViewCount(id);
    }

    @Override
    public void adjustCommentCount(String id, int delta) {
        studyDocumentMapper.adjustCommentCount(id, delta);
    }

    @Override
    public boolean hasReaction(String docId, Long userId, int reactionType) {
        return docReactionMapper.countReaction(docId, userId, reactionType) > 0;
    }

    @Override
    public Set<String> findReactedDocIds(Long userId, List<String> docIds, int reactionType) {
        if (userId == null || docIds == null || docIds.isEmpty()) {
            return Collections.emptySet();
        }
        return new HashSet<>(docReactionMapper.selectReactedDocIds(userId, docIds, reactionType));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addLike(String docId, Long userId) {
        int inserted = docReactionMapper.insertIgnore(docId, userId, ReactionType.LIKE.getCode());
        if (inserted > 0) {
            studyDocumentMapper.adjustLikeCount(docId, 1);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeLike(String docId, Long userId) {
        int deleted = docReactionMapper.deleteReaction(docId, userId, ReactionType.LIKE.getCode());
        if (deleted > 0) {
            studyDocumentMapper.adjustLikeCount(docId, -1);
        }
    }

    @Override
    public void addSave(String docId, Long userId) {
        docReactionMapper.insertIgnore(docId, userId, ReactionType.SAVE.getCode());
    }

    @Override
    public void removeSave(String docId, Long userId) {
        docReactionMapper.deleteReaction(docId, userId, ReactionType.SAVE.getCode());
    }
}
