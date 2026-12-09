package com.studyhub.app.service;

import com.studyhub.app.dto.doc.RestoredDocumentVO;
import com.studyhub.app.dto.doc.TrashedDocumentVO;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.DocConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.event.DomainEventPublisher;
import com.studyhub.domain.event.HonorActivityChangedEvent;
import com.studyhub.domain.model.DocAttachment;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.AttachmentRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.DocumentRevisionRepository;
import com.studyhub.domain.port.DocumentTrashRepository;
import com.studyhub.domain.port.RagIndexRepository;
import com.studyhub.domain.port.TopicRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneOffset;
import java.util.Map;
import java.util.Objects;

/** 串行裁决同一文档的移入、恢复、永久删除与到期清理。 */
@Service
@RequiredArgsConstructor
public class DocumentTrashService {
    private static final int RETENTION_DAYS = 30;

    private final DocumentRepository documents;
    private final DocumentTrashRepository trash;
    private final AttachmentRepository attachments;
    private final TopicRepository topics;
    private final DocumentRevisionRepository revisions;
    private final RagIndexRepository index;
    private final DomainEventPublisher events;
    private final AuditLogRecorder audit;

    /** 读取当前用户的有效回收站条目，管理端允许管理员读取全站。 */
    @Transactional(readOnly = true)
    public PageResult<TrashedDocumentVO> list(AuthenticatedUser user, boolean all, PageQuery query) {
        if (user == null || (all && !RolePolicy.isAdmin(user))) {
            throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DOC_FORBIDDEN);
        }
        PageResult<StudyDocument> page = trash.page(all ? null : user.getUserId(), query);
        return PageResult.of(page.getItems().stream().map(doc -> toVO(doc, user, all)).toList(),
                page.getTotal(), page.getPage(), page.getSize());
    }

    /** 隐藏文档并登记索引移除。重复移入时沿用原回收时间。 */
    @Transactional(rollbackFor = Exception.class)
    public void moveToTrash(AuthenticatedUser user, String id) {
        StudyDocument doc = lockDocument(id);
        requireManage(doc, user, RolePolicy.isAdmin(user));
        if (doc.getDeletedAt() != null) return;
        trash.moveToTrash(id, user.getUserId(), RETENTION_DAYS);
        index.enqueueDeletion(id, nextRevision(doc));
        events.publish(HonorActivityChangedEvent.forUser(doc.getAuthorId()));
        audit.record(user.getUserId(), "DOCUMENT_TRASH_MOVE", "DOCUMENT:" + id,
                Map.of("status", DocStatus.fromCode(doc.getStatus()).name()), Map.of("trashed", true), null, null);
    }

    /** 恢复原 ID；被治理下架的文档恢复到下架状态。 */
    @Transactional(rollbackFor = Exception.class)
    public RestoredDocumentVO restore(AuthenticatedUser user, String id, boolean adminView, String clientIp) {
        StudyDocument doc = requireTrashed(id, user, adminView);
        DocStatus status = isTakenDown(doc) ? DocStatus.TAKEN_DOWN : DocStatus.DRAFT;
        if (!trash.restore(id, status.getCode())) {
            throw new BizException(ErrorCode.GONE, "文档已超过回收保留期限");
        }
        audit.record(user.getUserId(), "DOCUMENT_TRASH_RESTORE", "DOCUMENT:" + id,
                Map.of("trashed", true), Map.of("status", status.name()), null, clientIp);
        return new RestoredDocumentVO(id, status.name());
    }

    /** 立即关闭恢复资格，交由清理任务处理内容和文件。 */
    @Transactional(rollbackFor = Exception.class)
    public void requestPurge(AuthenticatedUser user, String id, boolean adminView, String clientIp) {
        requireTrashed(id, user, adminView);
        if (trash.isPurgeDue(id)) return;
        trash.requestPurge(id);
        audit.record(user.getUserId(), "DOCUMENT_TRASH_PURGE_REQUEST", "DOCUMENT:" + id,
                Map.of("trashed", true), Map.of("purgeRequested", true), null, clientIp);
    }

    /** 删除已到期文档数据，并在同一事务内登记待删除的附件对象。 */
    @Transactional(rollbackFor = Exception.class)
    public void purgeDue(String id) {
        StudyDocument doc = documents.findIncludingTrashedForUpdate(id).orElse(null);
        if (doc == null || doc.getDeletedAt() == null || !trash.isPurgeDue(id)) return;
        trash.enqueueObjects(attachments.findByDocId(id).stream().map(DocAttachment::getObjectKey).distinct().toList());
        attachments.deleteByDocId(id);
        documents.deleteReactionsByDocId(id);
        trash.deleteDerivedData(id);
        topics.clearRelatedDocId(id);
        revisions.deleteByDocumentId(id);
        documents.deleteById(id);
        audit.record(null, "DOCUMENT_TRASH_PURGED", "DOCUMENT:" + id,
                null, Map.of("purged", true), "回收站后台清理", null);
    }

    private StudyDocument lockDocument(String id) {
        return documents.findIncludingTrashedForUpdate(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, DocConstants.MSG_DOC_NOT_FOUND));
    }

    private StudyDocument requireTrashed(String id, AuthenticatedUser user, boolean adminView) {
        StudyDocument doc = lockDocument(id);
        requireManage(doc, user, adminView);
        if (doc.getDeletedAt() == null) {
            throw new BizException(ErrorCode.CONFLICT, "文档不在回收站中");
        }
        return doc;
    }

    private void requireManage(StudyDocument doc, AuthenticatedUser user, boolean adminView) {
        if (!canManage(doc, user, adminView)) {
            throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DOC_FORBIDDEN);
        }
    }

    private boolean canManage(StudyDocument doc, AuthenticatedUser user, boolean adminView) {
        if (user == null) return false;
        if (adminView) return RolePolicy.isAdmin(user);
        return Objects.equals(doc.getAuthorId(), user.getUserId())
                && (!isTakenDown(doc) || RolePolicy.isAdmin(user));
    }

    private boolean isTakenDown(StudyDocument doc) {
        return Integer.valueOf(DocStatus.TAKEN_DOWN.getCode()).equals(doc.getStatus());
    }

    private long nextRevision(StudyDocument doc) {
        return (doc.getVersion() == null ? 0L : doc.getVersion()) + 1;
    }

    private TrashedDocumentVO toVO(StudyDocument doc, AuthenticatedUser user, boolean adminView) {
        return new TrashedDocumentVO(doc.getId(), doc.getAuthorId(), doc.getTitle(),
                DocStatus.fromCode(doc.getDeletedStatus()).name(), DocStatus.fromCode(doc.getStatus()).name(),
                doc.getDeletedAt().toInstant(ZoneOffset.UTC), doc.getPurgeAt().toInstant(ZoneOffset.UTC),
                canManage(doc, user, adminView));
    }
}
