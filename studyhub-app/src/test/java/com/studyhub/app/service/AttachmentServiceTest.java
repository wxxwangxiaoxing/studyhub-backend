package com.studyhub.app.service;

import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;

import com.studyhub.app.dto.attachment.AttachmentVO;
import com.studyhub.app.dto.attachment.InitUploadRequest;
import com.studyhub.app.dto.attachment.InitUploadResponse;
import com.studyhub.app.dto.attachment.UploadImagesResponse;
import com.studyhub.app.service.impl.AttachmentServiceImpl;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.AttachmentKind;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.UploadStatus;
import com.studyhub.domain.model.DocAttachment;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.model.UploadChunk;
import com.studyhub.domain.model.UploadSession;
import com.studyhub.domain.port.AttachmentRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.StorageService;
import com.studyhub.domain.port.UploadRepository;
import com.studyhub.infra.storage.LocalIsolatedStorageService;
import com.studyhub.domain.event.DomainEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttachmentServiceTest {

    @TempDir
    Path tempDir;

    @Mock
    private AttachmentRepository attachmentRepository;
    @Mock
    private DocumentRepository documentRepository;

    private StorageService storageService;
    private UploadRepository uploadRepository;
    private AttachmentService attachmentService;

    @Mock
    private com.studyhub.domain.port.DocumentTrashRepository trashRepository;

    @BeforeEach
    void setUp() {
        storageService = new LocalIsolatedStorageService(tempDir.toString());
        uploadRepository = new InMemoryUploadRepository();
        attachmentService = new AttachmentServiceImpl(attachmentRepository, documentRepository, storageService,
                mock(DomainEventPublisher.class), uploadRepository, trashRepository);
    }

    @Test
    void uploadInlineImagesRejectsSvgAndMagicMismatch() {
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(document(DocStatus.DRAFT)));
        MockMultipartFile svg = new MockMultipartFile("files", "xss.svg", "image/svg+xml", "<svg/>".getBytes());
        BizException svgEx = assertThrows(BizException.class,
                () -> attachmentService.uploadInlineImages(author(101L), new MultipartFile[]{svg}, "doc-1"));
        assertEquals(ErrorCode.BAD_REQUEST, svgEx.getErrorCode());

        MockMultipartFile fakePng = new MockMultipartFile("files", "evil.png", "image/png", "not-a-png".getBytes());
        BizException magicEx = assertThrows(BizException.class,
                () -> attachmentService.uploadInlineImages(author(101L), new MultipartFile[]{fakePng}, "doc-1"));
        assertEquals(ErrorCode.BAD_REQUEST, magicEx.getErrorCode());
    }

    @Test
    void uploadInlineImagesAcceptsValidPng() {
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        MockMultipartFile validPng = new MockMultipartFile("files", "diagram.png", "image/png", pngBytes);
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(document(DocStatus.DRAFT)));

        UploadImagesResponse resp = attachmentService.uploadInlineImages(author(101L),
                new MultipartFile[]{validPng}, "doc-1");

        assertEquals(1, resp.getUrls().size());
        assertTrue(resp.getUrls().get(0).startsWith("/api/v1/attachments/att-"));
        verify(attachmentRepository).insert(any(DocAttachment.class));
    }

    @Test
    void initChunkUploadSupportsInstantUploadBySha256() {
        String sha256 = "a".repeat(64);
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(document(DocStatus.DRAFT)));
        DocAttachment existing = DocAttachment.builder()
                .id("att-exist")
                .fileName("demo.pdf")
                .ext("pdf")
                .kind(AttachmentKind.PDF.getCode())
                .sha256(sha256)
                .build();
        when(attachmentRepository.findByDocIdAndSha256("doc-1", sha256, "pdf")).thenReturn(Optional.of(existing));

        InitUploadRequest req = new InitUploadRequest();
        req.setFileName("demo.pdf");
        req.setSizeBytes(1024);
        req.setSha256("A".repeat(64));
        req.setDocId("doc-1");

        AuthenticatedUser author = new TestAuthenticatedUser(101L, "lin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.AUTHOR), List.of());
        InitUploadResponse resp = attachmentService.initChunkUpload(author, req);

        assertTrue(resp.isInstantUpload());
        assertEquals("att-exist", resp.getAttachment().getId());
    }

    @Test
    void chunkUploadAndCompleteVerifiesMagicBytesAndMarksArchiveRequiresAuth() {
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(document(DocStatus.DRAFT)));
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(document(DocStatus.DRAFT)));
        when(attachmentRepository.insertIfAbsent(any(DocAttachment.class))).thenReturn(true);
        AuthenticatedUser author = new TestAuthenticatedUser(101L, "lin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.AUTHOR), List.of());
        byte[] zipBytes = new byte[]{'P', 'K', 0x03, 0x04, 0x14, 0x00, 0x00, 0x00};

        InitUploadRequest req = new InitUploadRequest();
        req.setFileName("bundle.zip");
        req.setSizeBytes(zipBytes.length);
        req.setDocId("doc-1");

        InitUploadResponse init = attachmentService.initChunkUpload(author, req);
        assertFalse(init.isInstantUpload());
        assertEquals(1, init.getTotalChunks());

        attachmentService.uploadChunk(author, init.getUploadId(), 0, new ByteArrayInputStream(zipBytes));
        AttachmentVO completed = attachmentService.completeChunkUpload(author, init.getUploadId());

        assertEquals("ARCHIVE", completed.getKind());
        assertTrue(completed.getRequiresAuth());
        verify(attachmentRepository).insertIfAbsent(any(DocAttachment.class));
    }

    @Test
    void downloadRequiresAuthForArchiveAndPreviewRejectsArchive() {
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(document(DocStatus.PUBLISHED)));
        DocAttachment archive = DocAttachment.builder()
                .id("att-zip")
                .docId("doc-1")
                .kind(AttachmentKind.ARCHIVE.getCode())
                .requiresAuth(true)
                .build();
        when(attachmentRepository.findById("att-zip")).thenReturn(Optional.of(archive));

        BizException previewEx = assertThrows(BizException.class, () -> attachmentService.getForPreview("att-zip", null));
        assertEquals(ErrorCode.BAD_REQUEST, previewEx.getErrorCode());

        BizException downloadEx = assertThrows(BizException.class, () -> attachmentService.getForDownload("att-zip", null));
        assertEquals(ErrorCode.UNAUTHORIZED, downloadEx.getErrorCode());
    }

    @Test
    void draftFilesAreAvailableToTheirAuthorAndPublishedImagesArePublic() {
        DocAttachment image = DocAttachment.builder().id("att-image").docId("doc-1")
                .kind(AttachmentKind.IMAGE.getCode()).build();
        when(attachmentRepository.findById("att-image")).thenReturn(Optional.of(image));
        StudyDocument draft = document(DocStatus.DRAFT);
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(draft));

        var authorAccess = attachmentService.getForPreview("att-image", author(101L));
        assertEquals(image.getObjectKey(), authorAccess.getObjectKey());
        assertEquals(image.getFileName(), authorAccess.getFileName());
        assertEquals(ErrorCode.UNAUTHORIZED, assertThrows(BizException.class,
                () -> attachmentService.getForPreview("att-image", null)).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> attachmentService.getForDownload("att-image", author(202L))).getErrorCode());
        draft.setStatus(DocStatus.PUBLISHED.getCode());
        var publicAccess = attachmentService.getForPreview("att-image", null);
        assertEquals(image.getObjectKey(), publicAccess.getObjectKey());
        assertEquals(image.getFileName(), publicAccess.getFileName());
    }

    @Test
    void deletedAttachmentQueuesObjectWithoutDeletingItInline() {
        String key = storageService.store(new ByteArrayInputStream(new byte[]{1}), "stored.pdf", "application/pdf");
        var attachment = DocAttachment.builder().id("att-1").docId("doc-1").objectKey(key).build();
        when(attachmentRepository.findById("att-1")).thenReturn(Optional.of(attachment));
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(document(DocStatus.DRAFT)));
        when(attachmentRepository.deleteById("att-1")).thenReturn(1);

        attachmentService.deleteAttachment("att-1", author(101L));

        verify(trashRepository).enqueueObjects(List.of(key));
        assertEquals(1L, storageService.size(key));
    }

    private StudyDocument document(DocStatus status) {
        return StudyDocument.builder().id("doc-1").authorId(101L).status(status.getCode()).build();
    }

    private AuthenticatedUser author(Long id) {
        return new TestAuthenticatedUser(id, "author", "jti", Instant.now().plusSeconds(60),
                List.of(RolePolicy.AUTHOR), List.of());
    }

    @Test
    void storageLoadRangeReadsExactSlice() throws Exception {
        byte[] data = "0123456789".getBytes(StandardCharsets.UTF_8);
        String key = storageService.store(new ByteArrayInputStream(data), "sample.pdf", "application/pdf");

        try (var in = storageService.loadRange(key, 2, 4)) {
            byte[] slice = in.readAllBytes();
            assertEquals("2345", new String(slice, StandardCharsets.UTF_8));
        }
    }

    private static final class InMemoryUploadRepository implements UploadRepository {

        private final Map<String, UploadSession> sessions = new LinkedHashMap<>();
        private final Map<String, UploadChunk> chunks = new LinkedHashMap<>();

        @Override
        public synchronized Optional<UploadSession> findOwned(String uploadId, Long userId) {
            return Optional.ofNullable(sessions.get(uploadId))
                    .filter(session -> session.getUserId().equals(userId));
        }

        @Override
        public synchronized Optional<UploadSession> findForUpdate(String uploadId, Long userId, boolean administrator) {
            return Optional.ofNullable(sessions.get(uploadId))
                    .filter(session -> session.getUserId().equals(userId) || administrator);
        }

        @Override
        public synchronized Optional<UploadSession> findByIdempotency(Long userId, String idempotencyKey) {
            return sessions.values().stream()
                    .filter(session -> session.getUserId().equals(userId))
                    .filter(session -> idempotencyKey.equals(session.getIdempotencyKey()))
                    .findFirst();
        }

        @Override
        public synchronized int insertIgnore(UploadSession session) {
            boolean duplicate = session.getIdempotencyKey() != null && sessions.values().stream()
                    .anyMatch(existing -> existing.getUserId().equals(session.getUserId())
                            && session.getIdempotencyKey().equals(existing.getIdempotencyKey()));
            if (duplicate || sessions.containsKey(session.getUploadId())) {
                return 0;
            }
            sessions.put(session.getUploadId(), session);
            return 1;
        }

        @Override
        public synchronized List<UploadChunk> findChunks(String uploadId, Long userId, String documentId) {
            UploadSession session = sessions.get(uploadId);
            if (session == null || !session.getUserId().equals(userId)
                    || !session.getDocumentId().equals(documentId)) {
                return List.of();
            }
            List<UploadChunk> result = new ArrayList<>();
            for (UploadChunk chunk : chunks.values()) {
                if (uploadId.equals(chunk.getUploadId())) {
                    result.add(chunk);
                }
            }
            result.sort(java.util.Comparator.comparingInt(UploadChunk::getChunkIndex));
            return result;
        }

        @Override
        public synchronized Optional<UploadChunk> findChunk(String uploadId, Integer chunkIndex,
                                                             Long userId, String documentId) {
            return findChunks(uploadId, userId, documentId).stream()
                    .filter(chunk -> chunk.getChunkIndex().equals(chunkIndex))
                    .findFirst();
        }

        @Override
        public synchronized int upsertChunk(UploadChunk chunk, Long userId, String documentId) {
            UploadSession session = sessions.get(chunk.getUploadId());
            if (session == null || !session.getUserId().equals(userId)
                    || !session.getDocumentId().equals(documentId)
                    || (session.getStatus() != UploadStatus.INITIATED && session.getStatus() != UploadStatus.UPLOADING)) {
                return 0;
            }
            chunks.put(chunk.getUploadId() + ":" + chunk.getChunkIndex(), chunk);
            return 1;
        }

        @Override
        public synchronized int updateStatus(String uploadId, Long userId, String documentId,
                                             UploadStatus status, long expectedVersion) {
            UploadSession session = sessions.get(uploadId);
            if (session == null || !session.getUserId().equals(userId)
                    || !session.getDocumentId().equals(documentId) || session.getVersion() != expectedVersion) {
                return 0;
            }
            session.setStatus(status);
            session.setVersion(session.getVersion() + 1);
            return 1;
        }

        @Override
        public synchronized int markCompleted(String uploadId, Long userId, String documentId,
                                              String attachmentId, long expectedVersion) {
            UploadSession session = sessions.get(uploadId);
            if (session == null || !session.getUserId().equals(userId)
                    || !session.getDocumentId().equals(documentId) || session.getVersion() != expectedVersion
                    || (session.getStatus() != UploadStatus.INITIATED && session.getStatus() != UploadStatus.UPLOADING)) {
                return 0;
            }
            session.setStatus(UploadStatus.COMPLETED);
            session.setCompletedAttachmentId(attachmentId);
            session.setVersion(session.getVersion() + 1);
            return 1;
        }

        @Override
        public synchronized int deleteChunks(String uploadId, Long userId, String documentId) {
            UploadSession session = sessions.get(uploadId);
            if (session == null || !session.getUserId().equals(userId)
                    || !session.getDocumentId().equals(documentId)) {
                return 0;
            }
            return chunks.entrySet().removeIf(entry -> uploadId.equals(entry.getValue().getUploadId())) ? 1 : 0;
        }

        @Override
        public synchronized List<UploadSession> findExpired(LocalDateTime now, int limit) {
            return sessions.values().stream()
                    .filter(session -> session.getStatus() == UploadStatus.INITIATED
                            || session.getStatus() == UploadStatus.UPLOADING)
                    .filter(session -> !session.getExpiresAt().isAfter(now))
                    .limit(limit)
                    .toList();
        }

        @Override
        public synchronized List<UploadSession> findTerminal(LocalDateTime cutoff, int limit) {
            return sessions.values().stream()
                    .filter(session -> session.getStatus() == UploadStatus.COMPLETED
                            || session.getStatus() == UploadStatus.CANCELLED
                            || session.getStatus() == UploadStatus.EXPIRED)
                    .filter(session -> !session.getUpdatedAt().isAfter(cutoff))
                    .limit(limit)
                    .toList();
        }

        @Override
        public synchronized int touchTerminalCleanupAttempt(String uploadId, LocalDateTime attemptedAt) {
            UploadSession session = sessions.get(uploadId);
            if (session == null) return 0;
            session.setUpdatedAt(attemptedAt);
            return 1;
        }

        @Override
        public synchronized int expire(String uploadId, LocalDateTime now) {
            UploadSession session = sessions.get(uploadId);
            if (session == null || (session.getStatus() != UploadStatus.INITIATED
                    && session.getStatus() != UploadStatus.UPLOADING) || session.getExpiresAt().isAfter(now)) {
                return 0;
            }
            session.setStatus(UploadStatus.EXPIRED);
            session.setVersion(session.getVersion() + 1);
            return 1;
        }

        @Override
        public synchronized Set<String> findAllUploadIds() {
            return new LinkedHashSet<>(sessions.keySet());
        }

        @Override
        public synchronized int deleteOrphanChunks() {
            return chunks.entrySet().removeIf(entry -> !sessions.containsKey(entry.getValue().getUploadId())) ? 1 : 0;
        }
    }
}
