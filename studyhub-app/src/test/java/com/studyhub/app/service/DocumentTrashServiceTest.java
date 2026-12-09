package com.studyhub.app.service;

import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.event.DomainEventPublisher;
import com.studyhub.domain.model.DocAttachment;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.AttachmentRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.DocumentRevisionRepository;
import com.studyhub.domain.port.DocumentTrashRepository;
import com.studyhub.domain.port.RagIndexRepository;
import com.studyhub.domain.port.StorageService;
import com.studyhub.domain.port.TopicRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentTrashServiceTest {
    private static final String DOC_ID = "doc-trash";
    private static final TestAuthenticatedUser OWNER = user(101L, RolePolicy.AUTHOR);
    private static final TestAuthenticatedUser ADMIN = user(102L, RolePolicy.ADMIN);

    @Mock private DocumentRepository documents;
    @Mock private DocumentTrashRepository trash;
    @Mock private AttachmentRepository attachments;
    @Mock private TopicRepository topics;
    @Mock private DocumentRevisionRepository revisions;
    @Mock private RagIndexRepository index;
    @Mock private DomainEventPublisher events;
    @Mock private AuditLogRecorder audit;
    @Mock private StorageService storage;
    @InjectMocks private DocumentTrashService service;

    @Test
    void moveQueuesIndexDeletionAndRepeatingKeepsTheOriginalDeadline() {
        StudyDocument doc = document(DocStatus.PUBLISHED, false);
        when(documents.findIncludingTrashedForUpdate(DOC_ID)).thenReturn(Optional.of(doc));
        service.moveToTrash(OWNER, DOC_ID);
        doc.setDeletedAt(LocalDateTime.now());
        service.moveToTrash(OWNER, DOC_ID);

        var ordered = inOrder(trash, index);
        ordered.verify(trash).moveToTrash(DOC_ID, 101L, 30);
        ordered.verify(index).enqueueDeletion(DOC_ID, 9L);
        verifyNoInteractions(attachments, revisions);
    }

    @Test
    void originalOwnerRestoresPublishedDocumentAsDraftWithSameId() {
        when(documents.findIncludingTrashedForUpdate(DOC_ID)).thenReturn(Optional.of(document(DocStatus.PUBLISHED, true)));
        when(trash.restore(DOC_ID, DocStatus.DRAFT.getCode())).thenReturn(true);
        var result = service.restore(OWNER, DOC_ID, false, null);
        assertEquals(DOC_ID, result.id());
        assertEquals("DRAFT", result.status());
        verifyNoInteractions(attachments, revisions, index, events);
    }

    @Test
    void moderationDuringTrashBlocksAuthorAndAdminRestoreKeepsTakenDownStatus() {
        StudyDocument doc = document(DocStatus.TAKEN_DOWN, true);
        doc.setDeletedStatus(DocStatus.PUBLISHED.getCode());
        when(documents.findIncludingTrashedForUpdate(DOC_ID)).thenReturn(Optional.of(doc));
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> service.restore(OWNER, DOC_ID, false, null)).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> service.requestPurge(OWNER, DOC_ID, false, null)).getErrorCode());
        when(trash.restore(DOC_ID, DocStatus.TAKEN_DOWN.getCode())).thenReturn(true);
        assertEquals("TAKEN_DOWN", service.restore(ADMIN, DOC_ID, true, null).status());
    }

    @Test
    void expiredDocumentCannotBeRestoredAndPurgesWithDurableAttachmentWork() {
        when(documents.findIncludingTrashedForUpdate(DOC_ID)).thenReturn(Optional.of(document(DocStatus.DRAFT, true)));
        assertEquals(ErrorCode.GONE, assertThrows(BizException.class,
                () -> service.restore(OWNER, DOC_ID, false, null)).getErrorCode());
        when(trash.isPurgeDue(DOC_ID)).thenReturn(true);
        when(attachments.findByDocId(DOC_ID)).thenReturn(List.of(DocAttachment.builder().objectKey("objects/zip-1").build()));
        service.purgeDue(DOC_ID);
        var ordered = inOrder(trash, attachments, documents);
        ordered.verify(trash).enqueueObjects(List.of("objects/zip-1"));
        ordered.verify(attachments).deleteByDocId(DOC_ID);
        ordered.verify(documents).deleteById(DOC_ID);
        verify(revisions).deleteByDocumentId(DOC_ID);
        verifyNoInteractions(storage);
    }

    @Test
    void fileDeletionFailureIsRetriedBeforeAcknowledgingTheObject() {
        var pending = new DocumentTrashRepository.PendingObject("objects/zip-1", 1);
        when(trash.findPurgeDue(50)).thenReturn(List.of());
        when(trash.dueObjects(100)).thenReturn(List.of(pending));
        doThrow(new IllegalStateException("disk unavailable")).doNothing().when(storage).delete(pending.objectKey());
        var cleanup = new DocumentTrashCleanup(trash, service, storage);

        cleanup.run();
        verify(trash).retryObject(pending, 120);
        verify(trash, never()).acknowledgeObject(any());
        cleanup.run();
        verify(trash).acknowledgeObject(pending.objectKey());
    }

    private static TestAuthenticatedUser user(Long id, String role) {
        return new TestAuthenticatedUser(id, "trash-test", "jti", Instant.now().plusSeconds(60),
                List.of(role), List.of());
    }

    private static StudyDocument document(DocStatus status, boolean inTrash) {
        return StudyDocument.builder().id(DOC_ID).authorId(101L).status(status.getCode()).version(8L)
                .deletedAt(inTrash ? LocalDateTime.now() : null).build();
    }
}
