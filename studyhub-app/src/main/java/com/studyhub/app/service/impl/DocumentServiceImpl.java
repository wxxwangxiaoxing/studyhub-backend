package com.studyhub.app.service.impl;

import com.studyhub.common.auth.RolePolicy;

import com.studyhub.app.dto.attachment.AttachmentVO;
import com.studyhub.app.service.RagRetrievalService;
import com.studyhub.domain.port.AttachmentRepository;
import com.studyhub.domain.port.RagIndexRepository.SyncedRevision;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.doc.DocumentDetailVO;
import com.studyhub.app.dto.doc.DocumentListItemVO;
import com.studyhub.app.dto.doc.DocumentQueryRequest;
import com.studyhub.app.dto.doc.DocumentRevisionDetailVO;
import com.studyhub.app.dto.doc.DocumentRevisionSummaryVO;
import com.studyhub.app.dto.doc.ReactionStateVO;
import com.studyhub.app.dto.doc.SaveDocumentRequest;
import com.studyhub.app.service.DictService;
import com.studyhub.app.service.DocumentService;
import com.studyhub.app.service.DocumentTrashService;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.constant.DictConstants;
import com.studyhub.common.constant.DocConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.AiTargetType;
import com.studyhub.domain.enums.DocumentSummarySource;
import com.studyhub.domain.enums.ReactionType;
import com.studyhub.domain.event.HonorActivityChangedEvent;
import com.studyhub.domain.event.DocumentPublishedEvent;
import com.studyhub.domain.event.DomainEventPublisher;
import com.studyhub.domain.model.AiSummary;
import com.studyhub.domain.model.DocumentRevision;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.AiSummaryRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.DocumentRevisionRepository;
import com.studyhub.domain.port.DocumentRevisionRepository.Origin;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.common.auth.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 知识库文档与互动服务实现。
 */
@Service
@RequiredArgsConstructor
public class DocumentServiceImpl implements DocumentService {

    private final DocumentRepository documentRepository;
    private final AttachmentRepository attachmentRepository;
    private final UserRepository userRepository;
    private final DomainEventPublisher domainEventPublisher;
    private final ObjectMapper objectMapper;
    private final RagRetrievalService ragRetrievalService;
    private final DictService dictService;
    private final AiSummaryRepository aiSummaryRepository;
    private final DocumentRevisionRepository revisions;
    private final DocumentTrashService trash;

    @Override
    public PageResult<DocumentListItemVO> listDocuments(DocumentQueryRequest query, AuthenticatedUser currentUser) {
        DocStatus requestedStatus = DocStatus.fromNameOrNull(query.getStatus());
        if (requestedStatus == null && query.getStatus() != null && !query.getStatus().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, DocConstants.MSG_INVALID_STATUS);
        }
        int statusCode = requestedStatus == null ? DocStatus.PUBLISHED.getCode() : requestedStatus.getCode();
        Long authorFilter = null;

        if (requestedStatus == DocStatus.DRAFT) {
            if (currentUser == null) {
                throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DRAFT_QUERY_FORBIDDEN);
            }
            authorFilter = currentUser.getUserId();
        } else if (requestedStatus == DocStatus.TAKEN_DOWN && !RolePolicy.isAdmin(currentUser)) {
            throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DOC_FORBIDDEN);
        }

        String sortColumn = resolveSortColumn(query.getSortBy());
        String keyword = query.getKeyword() == null ? null : query.getKeyword().trim();
        PageResult<StudyDocument> page;
        if (statusCode == DocStatus.PUBLISHED.getCode() && keyword != null && !keyword.isBlank()) {
            List<SyncedRevision> semanticMatches = ragRetrievalService.forLibrary(keyword, query.getCategory());
            String searchSort = query.getSortBy() == null || query.getSortBy().isBlank() ? "relevance" : sortColumn;
            page = documentRepository.searchDocuments(
                    query.getCategory(), keyword, semanticMatches, searchSort, query.isAsc(), query);
        } else {
            page = documentRepository.pageDocuments(
                    query.getCategory(), keyword, statusCode, authorFilter, sortColumn, query.isAsc(), query);
        }

        return toListPage(page, currentUser == null ? null : currentUser.getUserId());
    }

    @Override
    public PageResult<DocumentListItemVO> listMyDrafts(Long userId, PageQuery pageQuery) {
        PageResult<StudyDocument> page = documentRepository.pageDocuments(
                null, null, DocStatus.DRAFT.getCode(), userId, DocConstants.DEFAULT_SORT_COLUMN, false, pageQuery);
        return toListPage(page, userId);
    }

    @Override
    public DocumentDetailVO getDocumentDetail(String docId, AuthenticatedUser currentUser) {
        StudyDocument doc = requireDocument(docId);
        DocStatus status = DocStatus.fromCode(doc.getStatus());
        if (status != DocStatus.PUBLISHED && !canManageDocument(doc, currentUser)) {
            throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DOC_FORBIDDEN);
        }

        int viewCount = doc.getViewCount() == null ? 0 : doc.getViewCount();
        if (status == DocStatus.PUBLISHED) {
            documentRepository.incrementViewCount(docId);
            viewCount += 1;
        }

        return buildDetailVO(doc, currentUser == null ? null : currentUser.getUserId(), viewCount);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentDetailVO createDocument(AuthenticatedUser principal, SaveDocumentRequest request) {
        DocStatus targetStatus = validateAndResolveSaveRequest(request);
        StudyDocument doc = newDocument(principal.getUserId(), targetStatus)
                .title(request.getTitle().trim())
                .summary(resolveSummary(request.getSummary(), request.getContentMd()))
                .summarySource(resolveSummarySource(request.getSummary()))
                .contentMd(request.getContentMd())
                .category(request.getCategory().trim())
                .tagsJson(serializeTags(request.getTags()))
                .build();
        return insertDocument(doc, Origin.SAVE);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentDetailVO updateDocument(AuthenticatedUser principal, String docId, SaveDocumentRequest request) {
        StudyDocument existing = documentRepository.findByIdForUpdate(docId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, DocConstants.MSG_DOC_NOT_FOUND));
        if (!canManageDocument(existing, principal)) {
            throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DOC_FORBIDDEN);
        }

        if (Integer.valueOf(DocStatus.TAKEN_DOWN.getCode()).equals(existing.getStatus()) && !RolePolicy.isAdmin(principal)) {
            throw new BizException(ErrorCode.FORBIDDEN, "审核下架的文档需由管理员处理");
        }

        DocStatus targetStatus = validateAndResolveSaveRequest(request);
        String title = request.getTitle().trim();
        String contentMd = request.getContentMd();
        String summary = resolveSummary(request.getSummary(), contentMd);
        String summarySource = resolveSummarySource(request.getSummary());
        String category = request.getCategory().trim();
        String tagsJson = serializeTags(request.getTags());
        boolean tagsChanged = !Objects.equals(existing.getTagsJson(), tagsJson)
                && !Objects.equals(parseTags(existing.getTagsJson()), parseTags(tagsJson));
        boolean snapshotChanged = !Objects.equals(existing.getStatus(), targetStatus.getCode())
                || !Objects.equals(existing.getTitle(), title)
                || !Objects.equals(existing.getSummary(), summary)
                || !Objects.equals(existing.getCategory(), category)
                || tagsChanged
                || !Objects.equals(existing.getContentMd(), contentMd);
        existing.setTitle(title);
        existing.setSummary(summary);
        existing.setSummarySource(summarySource);
        existing.setContentMd(contentMd);
        existing.setCategory(category);
        existing.setTagsJson(tagsJson);
        boolean wasPublished = DocStatus.PUBLISHED.getCode() == existing.getStatus();
        existing.setVersion((existing.getVersion() == null ? 0L : existing.getVersion()) + 1L);
        existing.setStatus(targetStatus.getCode());
        if (targetStatus == DocStatus.PUBLISHED) {
            existing.setAiIndexed(false);
        }

        documentRepository.update(existing);
        if (snapshotChanged) {
            revisions.capture(docId, principal.getUserId(), Origin.SAVE);
        }
        if (targetStatus == DocStatus.PUBLISHED) {
            publishDocumentEvent(existing);
        } else if (wasPublished) {
            domainEventPublisher.publish(HonorActivityChangedEvent.forUser(existing.getAuthorId()));
        }
        return buildDetailVO(requireDocument(docId), principal.getUserId(),
                existing.getViewCount() == null ? 0 : existing.getViewCount());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentDetailVO restoreRevision(AuthenticatedUser principal, String docId, long revision) {
        StudyDocument source = documentRepository.findByIdForUpdate(docId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, DocConstants.MSG_DOC_NOT_FOUND));
        requireRevisionAccess(source, principal);
        DocumentRevision snapshot = requireRevision(docId, revision);
        StudyDocument draft = newDocument(principal.getUserId(), DocStatus.DRAFT)
                .title(snapshot.getTitle())
                .summary(snapshot.getSummary())
                .summarySource(snapshot.getSummarySource())
                .category(snapshot.getCategory())
                .tagsJson(snapshot.getTagsJson())
                .contentMd(snapshot.getContentMd())
                .build();
        return insertDocument(draft, Origin.RESTORE);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<DocumentRevisionSummaryVO> listRevisions(AuthenticatedUser principal, String docId, PageQuery query) {
        requireRevisionAccess(requireDocument(docId), principal);
        PageResult<DocumentRevision> page = revisions.page(docId, query);
        return PageResult.of(page.getItems().stream().map(this::toRevisionSummary).toList(),
                page.getTotal(), page.getPage(), page.getSize());
    }

    @Override
    @Transactional(readOnly = true)
    public DocumentRevisionDetailVO getRevision(AuthenticatedUser principal, String docId, long revision) {
        requireRevisionAccess(requireDocument(docId), principal);
        DocumentRevision snapshot = requireRevision(docId, revision);
        return new DocumentRevisionDetailVO(toRevisionSummary(snapshot), snapshot.getSummary(),
                snapshot.getCategory(), parseTags(snapshot.getTagsJson()), snapshot.getContentMd());
    }

    @Override
    public void deleteDocument(AuthenticatedUser principal, String docId) {
        trash.moveToTrash(principal, docId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReactionStateVO likeDocument(Long userId, String docId) {
        StudyDocument doc = requirePublishedDocument(docId);
        documentRepository.addLike(docId, userId);
        domainEventPublisher.publish(HonorActivityChangedEvent.forUser(doc.getAuthorId()));
        return buildReactionState(docId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReactionStateVO unlikeDocument(Long userId, String docId) {
        StudyDocument doc = requirePublishedDocument(docId);
        documentRepository.removeLike(docId, userId);
        domainEventPublisher.publish(HonorActivityChangedEvent.forUser(doc.getAuthorId()));
        return buildReactionState(docId, userId);
    }

    @Override
    public ReactionStateVO saveDocument(Long userId, String docId) {
        requirePublishedDocument(docId);
        documentRepository.addSave(docId, userId);
        return buildReactionState(docId, userId);
    }

    @Override
    public ReactionStateVO unsaveDocument(Long userId, String docId) {
        requirePublishedDocument(docId);
        documentRepository.removeSave(docId, userId);
        return buildReactionState(docId, userId);
    }

    private PageResult<DocumentListItemVO> toListPage(PageResult<StudyDocument> page, Long currentUserId) {
        List<StudyDocument> docs = page.getItems();
        if (docs.isEmpty()) {
            return PageResult.of(Collections.emptyList(), page.getTotal(), page.getPage(), page.getSize());
        }

        Set<Long> authorIds = docs.stream().map(StudyDocument::getAuthorId).collect(Collectors.toSet());
        Map<Long, SysUser> authorMap = userRepository.findByIds(authorIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));

        List<String> docIds = docs.stream().map(StudyDocument::getId).toList();
        Set<String> likedIds = currentUserId == null
                ? Collections.emptySet()
                : documentRepository.findReactedDocIds(currentUserId, docIds, ReactionType.LIKE.getCode());
        Set<String> savedIds = currentUserId == null
                ? Collections.emptySet()
                : documentRepository.findReactedDocIds(currentUserId, docIds, ReactionType.SAVE.getCode());

        List<DocumentListItemVO> items = docs.stream().map(doc -> {
            SysUser author = authorMap.get(doc.getAuthorId());
            return DocumentListItemVO.builder()
                    .id(doc.getId())
                    .authorId(doc.getAuthorId())
                    .authorName(author == null ? "" : author.getDisplayName())
                    .authorAvatar(author == null ? "" : author.getAvatar())
                    .title(doc.getTitle())
                    .summary(doc.getSummary())
                    .category(doc.getCategory())
                    .tags(parseTags(doc.getTagsJson()))
                    .status(DocStatus.fromCode(doc.getStatus()).name())
                    .aiIndexed(Boolean.TRUE.equals(doc.getAiIndexed()))
                    .viewCount(doc.getViewCount())
                    .likeCount(doc.getLikeCount())
                    .commentCount(doc.getCommentCount())
                    .isLiked(likedIds.contains(doc.getId()))
                    .isSaved(savedIds.contains(doc.getId()))
                    .updatedAt(doc.getUpdatedAt())
                    .build();
        }).toList();

        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    private DocumentDetailVO buildDetailVO(StudyDocument doc, Long currentUserId, int viewCount) {
        SysUser author = userRepository.findById(doc.getAuthorId()).orElse(null);
        boolean isLiked = currentUserId != null
                && documentRepository.hasReaction(doc.getId(), currentUserId, ReactionType.LIKE.getCode());
        boolean isSaved = currentUserId != null
                && documentRepository.hasReaction(doc.getId(), currentUserId, ReactionType.SAVE.getCode());
        AiSummary aiSummary = aiSummaryRepository
                .findLatestSucceeded(AiTargetType.DOCUMENT.name(), doc.getId()).orElse(null);

        return DocumentDetailVO.builder()
                .id(doc.getId())
                .authorId(doc.getAuthorId())
                .authorName(author == null ? "" : author.getDisplayName())
                .authorAvatar(author == null ? "" : author.getAvatar())
                .title(doc.getTitle())
                .summary(doc.getSummary())
                .aiSummary(aiSummary == null ? null : aiSummary.getSummaryMd())
                .contentMd(doc.getContentMd())
                .category(doc.getCategory())
                .attachments(attachmentRepository.findByDocId(doc.getId()).stream().map(AttachmentVO::from).toList())
                .tags(parseTags(doc.getTagsJson()))
                .status(DocStatus.fromCode(doc.getStatus()).name())
                .aiIndexed(Boolean.TRUE.equals(doc.getAiIndexed()))
                .viewCount(viewCount)
                .likeCount(doc.getLikeCount())
                .commentCount(doc.getCommentCount())
                .isLiked(isLiked)
                .isSaved(isSaved)
                .createdAt(doc.getCreatedAt())
                .updatedAt(doc.getUpdatedAt())
                .build();
    }

    private ReactionStateVO buildReactionState(String docId, Long userId) {
        StudyDocument doc = requireDocument(docId);
        return ReactionStateVO.builder()
                .docId(docId)
                .isLiked(documentRepository.hasReaction(docId, userId, ReactionType.LIKE.getCode()))
                .isSaved(documentRepository.hasReaction(docId, userId, ReactionType.SAVE.getCode()))
                .likeCount(doc.getLikeCount())
                .build();
    }

    private StudyDocument requireDocument(String docId) {
        return documentRepository.findById(docId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, DocConstants.MSG_DOC_NOT_FOUND));
    }

    private StudyDocument.StudyDocumentBuilder newDocument(Long authorId, DocStatus status) {
        return StudyDocument.builder()
                .id("doc-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16))
                .authorId(authorId)
                .status(status.getCode())
                .version(1L)
                .aiIndexed(false)
                .viewCount(0)
                .likeCount(0)
                .commentCount(0);
    }

    private DocumentDetailVO insertDocument(StudyDocument document, Origin origin) {
        documentRepository.insert(document);
        revisions.capture(document.getId(), document.getAuthorId(), origin);
        if (DocStatus.PUBLISHED.getCode() == document.getStatus()) {
            publishDocumentEvent(document);
        }
        return buildDetailVO(requireDocument(document.getId()), document.getAuthorId(), 0);
    }

    private void requireRevisionAccess(StudyDocument document, AuthenticatedUser principal) {
        if (!canManageDocument(document, principal)) {
            throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DOC_FORBIDDEN);
        }
    }

    private DocumentRevision requireRevision(String docId, long revision) {
        return revisions.find(docId, revision)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "文档历史版本不存在"));
    }

    private DocumentRevisionSummaryVO toRevisionSummary(DocumentRevision revision) {
        return new DocumentRevisionSummaryVO(revision.getRevision(), revision.getTitle(),
                DocStatus.fromCode(revision.getStatus()).name(), revision.getOrigin(),
                revision.getEditorId(), revision.getSavedAt());
    }

    private StudyDocument requirePublishedDocument(String docId) {
        StudyDocument doc = requireDocument(docId);
        if (!Integer.valueOf(DocStatus.PUBLISHED.getCode()).equals(doc.getStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DOC_FORBIDDEN);
        }
        return doc;
    }

    private boolean canManageDocument(StudyDocument doc, AuthenticatedUser principal) {
        if (principal == null) {
            return false;
        }
        if (doc.getAuthorId().equals(principal.getUserId())) {
            return true;
        }
        return principal.getRoles() != null && principal.getRoles().contains(RolePolicy.ADMIN);
    }

    private DocStatus validateAndResolveSaveRequest(SaveDocumentRequest request) {
        String category = request.getCategory().trim();
        if (!dictService.listActiveLabelsByType(DictConstants.DOC_CATEGORY).contains(category)) {
            throw new BizException(ErrorCode.BAD_REQUEST, DocConstants.MSG_INVALID_CATEGORY);
        }
        DocStatus status = DocStatus.fromNameOrNull(request.getStatus());
        if (status != DocStatus.DRAFT && status != DocStatus.PUBLISHED) {
            throw new BizException(ErrorCode.BAD_REQUEST, DocConstants.MSG_INVALID_STATUS);
        }
        if (request.getTags() != null && request.getTags().size() > DocConstants.MAX_TAGS_COUNT) {
            throw new BizException(ErrorCode.BAD_REQUEST, DocConstants.MSG_TOO_MANY_TAGS);
        }
        return status;
    }

    private String resolveSortColumn(String sortBy) {
        if (sortBy == null || sortBy.isBlank()) {
            return DocConstants.DEFAULT_SORT_COLUMN;
        }
        return DocConstants.SORT_COLUMN_WHITELIST.getOrDefault(sortBy.trim(), DocConstants.DEFAULT_SORT_COLUMN);
    }

    private String resolveSummarySource(String requestedSummary) {
        return requestedSummary != null && !requestedSummary.isBlank()
                ? DocumentSummarySource.MANUAL.name() : DocumentSummarySource.RULE.name();
    }

    private String resolveSummary(String summary, String contentMd) {
        if (summary != null && !summary.isBlank()) {
            return summary.trim();
        }
        String plain = contentMd
                .replaceAll("```[\\s\\S]*?```", " ")
                .replaceAll("!\\[[^\\]]*\\]\\([^)]*\\)", " ")
                .replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1")
                .replaceAll("[#*`>_~\\-]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (plain.length() <= DocConstants.SUMMARY_AUTO_MAX_LENGTH) {
            return plain;
        }
        return plain.substring(0, DocConstants.SUMMARY_AUTO_MAX_LENGTH);
    }

    private String serializeTags(List<String> tags) {
        List<String> cleanTags = tags == null ? Collections.emptyList()
                : tags.stream().filter(t -> t != null && !t.isBlank()).map(String::trim).distinct().toList();
        try {
            return objectMapper.writeValueAsString(cleanTags);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private List<String> parseTags(String tagsJson) {
        if (tagsJson == null || tagsJson.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(tagsJson, new TypeReference<>() {});
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private void publishDocumentEvent(StudyDocument doc) {
        domainEventPublisher.publish(new DocumentPublishedEvent(
                doc.getId(),
                doc.getAuthorId(),
                doc.getTitle(),
                doc.getCategory(),
                null,
                doc.getVersion(),
                Instant.now()
        ));
    }
}
