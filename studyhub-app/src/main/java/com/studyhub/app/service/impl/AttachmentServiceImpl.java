package com.studyhub.app.service.impl;

import com.studyhub.app.dto.attachment.AttachmentAccessVO;
import com.studyhub.app.dto.attachment.AttachmentVO;
import com.studyhub.app.dto.attachment.ChunkUploadResponse;
import com.studyhub.app.dto.attachment.InitUploadRequest;
import com.studyhub.app.dto.attachment.InitUploadResponse;
import com.studyhub.app.dto.attachment.UploadImagesResponse;
import com.studyhub.app.dto.attachment.UploadStatusResponse;
import com.studyhub.app.service.AttachmentService;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.AttachmentConstants;
import com.studyhub.common.constant.DocConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.common.util.FileMagicValidator;
import com.studyhub.domain.enums.AttachmentKind;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.UploadStatus;
import com.studyhub.domain.event.DomainEventPublisher;
import com.studyhub.domain.event.HonorActivityChangedEvent;
import com.studyhub.domain.model.DocAttachment;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.model.UploadChunk;
import com.studyhub.domain.model.UploadSession;
import com.studyhub.domain.port.AttachmentRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.StorageService;
import com.studyhub.domain.port.UploadRepository;
import com.studyhub.domain.port.DocumentTrashRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * 附件安全上传、预览与持久化断点续传服务实现。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AttachmentServiceImpl implements AttachmentService {

    private final AttachmentRepository attachmentRepository;
    private final DocumentRepository documentRepository;
    private final StorageService storageService;
    private final DomainEventPublisher domainEventPublisher;
    private final UploadRepository uploadRepository;
    private final DocumentTrashRepository documentTrashRepository;

    @Value("${studyhub.upload.session-ttl-seconds:86400}")
    private long sessionTtlSeconds = 86400;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UploadImagesResponse uploadInlineImages(AuthenticatedUser principal, MultipartFile[] files, String docId) {
        if (files == null || files.length == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请至少选择一张图片");
        }
        List<String> urls = new ArrayList<>();
        String targetDocId = requireWritableDocument(docId, principal, true).getId();

        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                continue;
            }
            String originalName = file.getOriginalFilename();
            String ext = FileMagicValidator.extractAllowedExtension(originalName);
            if (!AttachmentConstants.IMAGE_EXTENSIONS.contains(ext)) {
                throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_EXT_NOT_ALLOWED);
            }
            if (file.getSize() > AttachmentConstants.MAX_IMAGE_BYTES) {
                throw new BizException(ErrorCode.PAYLOAD_TOO_LARGE, AttachmentConstants.MSG_SIZE_EXCEEDED);
            }

            byte[] bytes;
            try {
                bytes = file.getBytes();
            } catch (IOException e) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "读取上传图片失败");
            }
            FileMagicValidator.validateMagicBytes(ext, bytes);

            String sha256 = sha256Hex(bytes);
            Optional<DocAttachment> existing = attachmentRepository.findByDocIdAndSha256(targetDocId, sha256, ext);
            if (existing.isPresent()) {
                urls.add("/api/v1/attachments/" + existing.get().getId() + "/preview");
                continue;
            }

            String mime = resolveMimeType(ext, file.getContentType());
            String objectKey = storageService.store(new ByteArrayInputStream(bytes), originalName, mime);
            deleteOnRollback(objectKey);
            String attId = "att-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);

            DocAttachment att = DocAttachment.builder()
                    .id(attId)
                    .docId(targetDocId)
                    .objectKey(objectKey)
                    .fileName(originalName == null ? (attId + "." + ext) : originalName)
                    .ext(ext)
                    .mimeType(mime)
                    .sizeBytes((long) bytes.length)
                    .sha256(sha256)
                    .kind(AttachmentKind.IMAGE.getCode())
                    .description("Markdown 内联图片")
                    .downloadCount(0)
                    .requiresAuth(false)
                    .build();
            attachmentRepository.insert(att);
            urls.add("/api/v1/attachments/" + attId + "/preview");
        }

        if (urls.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "未接收到有效图片文件");
        }
        domainEventPublisher.publish(HonorActivityChangedEvent.forDocument(targetDocId));
        return UploadImagesResponse.builder().urls(urls).build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InitUploadResponse initChunkUpload(AuthenticatedUser principal, InitUploadRequest request) {
        return initChunkUpload(principal, request, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InitUploadResponse initChunkUpload(AuthenticatedUser principal, InitUploadRequest request,
                                              String idempotencyKey) {
        if (request.getSizeBytes() <= 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "文件大小必须大于 0");
        }
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        if (normalizedKey != null) {
            Optional<UploadSession> idempotent = uploadRepository.findByIdempotency(principal.getUserId(), normalizedKey);
            if (idempotent.isPresent()) {
                UploadSession session = idempotent.get();
                requireWritableDocument(session.getDocumentId(), principal, false);
                return toInitResponse(session);
            }
        }

        String docId = requireWritableDocument(request.getDocId(), principal, false).getId();
        String ext = FileMagicValidator.extractAllowedExtension(request.getFileName());
        AttachmentKind kind = resolveKind(ext);
        if (request.getSizeBytes() > maxSizeForKind(kind)) {
            throw new BizException(ErrorCode.PAYLOAD_TOO_LARGE, AttachmentConstants.MSG_SIZE_EXCEEDED);
        }

        String sha256 = normalizeSha256(request.getSha256());
        if (!sha256.isEmpty()) {
            Optional<DocAttachment> hit = attachmentRepository.findByDocIdAndSha256(docId, sha256, ext);
            if (hit.isPresent()) {
                DocAttachment attachment = hit.get();
                if (normalizedKey == null) {
                    return InitUploadResponse.builder()
                            .instantUpload(true)
                            .chunkSizeBytes(AttachmentConstants.CHUNK_SIZE_BYTES)
                            .totalChunks(calculateTotalChunks(request.getSizeBytes()))
                            .uploadedChunks(Collections.emptyList())
                            .receivedBytes(attachment.getSizeBytes() == null ? 0L : attachment.getSizeBytes())
                            .status(UploadStatus.COMPLETED.name())
                            .attachment(AttachmentVO.from(attachment))
                            .build();
                }
                UploadSession completed = newUploadSession(principal.getUserId(), docId, request, ext, sha256,
                        UploadStatus.COMPLETED, attachment.getId(), normalizedKey);
                uploadRepository.insertIgnore(completed);
                UploadSession stored = uploadRepository.findByIdempotency(principal.getUserId(), normalizedKey)
                        .orElseThrow(() -> new BizException(ErrorCode.INTERNAL_ERROR, "上传会话创建失败"));
                return toInitResponse(stored);
            }
        }

        UploadSession session = newUploadSession(principal.getUserId(), docId, request, ext, sha256,
                UploadStatus.INITIATED, null, normalizedKey);
        uploadRepository.insertIgnore(session);
        UploadSession stored = normalizedKey == null
                ? uploadRepository.findOwned(session.getUploadId(), principal.getUserId()).orElse(session)
                : uploadRepository.findByIdempotency(principal.getUserId(), normalizedKey)
                        .orElseThrow(() -> new BizException(ErrorCode.INTERNAL_ERROR, "上传会话创建失败"));
        return toInitResponse(stored);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChunkUploadResponse uploadChunk(AuthenticatedUser principal, String uploadId, int chunkIndex,
                                           InputStream chunkStream) {
        return uploadChunk(principal, uploadId, chunkIndex, chunkStream, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChunkUploadResponse uploadChunk(AuthenticatedUser principal, String uploadId, int chunkIndex,
                                           InputStream chunkStream, String chunkSha256) {
        UploadSession initial = requireOwnedSession(uploadId, principal);
        requireWritableDocument(initial.getDocumentId(), principal, false);
        validateChunkIndex(initial, chunkIndex);
        String requestedSha256 = normalizeSha256(chunkSha256);
        int expectedBytes = expectedChunkSize(initial, chunkIndex);
        StagedChunk staged = stageChunk(chunkStream, expectedBytes);
        try {
            if (!requestedSha256.isEmpty() && !requestedSha256.equals(staged.sha256())) {
                throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_CHUNK_CHECKSUM_MISMATCH);
            }

            UploadSession session = requireLockedSession(uploadId, principal);
            requireWritableDocument(session.getDocumentId(), principal, false);
            requireActiveSession(session);
            validateChunkIndex(session, chunkIndex);

            Optional<UploadChunk> existing = uploadRepository.findChunk(
                    session.getUploadId(), chunkIndex, session.getUserId(), session.getDocumentId());
            boolean duplicate = existing.filter(chunk -> chunk.getSha256().equalsIgnoreCase(staged.sha256())).isPresent();

            String objectKey;
            try (InputStream stagedInput = Files.newInputStream(staged.path())) {
                objectKey = storageService.storeChunk(session.getUploadId(), chunkIndex, stagedInput);
            } catch (IOException ex) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "写入上传分片失败");
            }
            UploadChunk chunk = UploadChunk.builder()
                    .uploadId(session.getUploadId())
                    .chunkIndex(chunkIndex)
                    .sizeBytes((long) staged.sizeBytes())
                    .sha256(staged.sha256())
                    .objectKey(objectKey)
                    .build();
            if (uploadRepository.upsertChunk(chunk, session.getUserId(), session.getDocumentId()) <= 0) {
                throw new BizException(ErrorCode.CONFLICT, "上传会话状态已变更，请重试");
            }
            if (uploadRepository.updateStatus(session.getUploadId(), session.getUserId(), session.getDocumentId(),
                    UploadStatus.UPLOADING, session.getVersion()) <= 0) {
                throw new BizException(ErrorCode.CONFLICT, "上传会话状态已变更，请重试");
            }
            return ChunkUploadResponse.builder()
                    .uploadId(session.getUploadId())
                    .chunkIndex(chunkIndex)
                    .received(true)
                    .duplicate(duplicate)
                    .sha256(staged.sha256())
                    .build();
        } finally {
            deleteTemporaryFile(staged.path());
        }
    }

    @Override
    public UploadStatusResponse getUploadStatus(AuthenticatedUser principal, String uploadId) {
        UploadSession session = requireOwnedSession(uploadId, principal);
        requireWritableDocument(session.getDocumentId(), principal, false);
        requireAvailableSession(session);
        List<UploadChunk> chunks = uploadRepository.findChunks(
                session.getUploadId(), session.getUserId(), session.getDocumentId());
        long receivedBytes = chunks.stream()
                .mapToLong(chunk -> chunk.getSizeBytes() == null ? 0L : chunk.getSizeBytes())
                .sum();
        if (session.getStatus() == UploadStatus.COMPLETED) {
            receivedBytes = session.getSizeBytes();
        }
        return UploadStatusResponse.builder()
                .uploadId(session.getUploadId())
                .totalChunks(session.getTotalChunks())
                .uploadedChunks(chunks.stream().map(UploadChunk::getChunkIndex).toList())
                .receivedBytes(receivedBytes)
                .totalBytes(session.getSizeBytes())
                .expiresAt(session.getExpiresAt())
                .status(session.getStatus().name())
                .build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AttachmentVO completeChunkUpload(AuthenticatedUser principal, String uploadId) {
        UploadSession session = requireLockedSession(uploadId, principal);
        if (session.getStatus() == UploadStatus.COMPLETED) {
            return AttachmentVO.from(requireCompletedAttachment(session));
        }
        requireWritableDocument(session.getDocumentId(), principal, true);
        requireActiveSession(session);

        List<UploadChunk> chunks = uploadRepository.findChunks(
                session.getUploadId(), session.getUserId(), session.getDocumentId());
        validateCompleteChunks(session, chunks);
        validateStoredChunks(session, chunks);

        StorageService.MergedObject merged = storageService.mergeChunks(
                session.getUploadId(), session.getTotalChunks(), session.getFileExt());
        String finalObjectKey = null;
        try {
            validateMergedObject(session, merged);
            Optional<DocAttachment> existing = attachmentRepository.findByDocIdAndSha256(
                    session.getDocumentId(), merged.sha256Hex(), session.getFileExt());
            if (existing.isPresent()) {
                storageService.delete(merged.objectKey());
                markCompletedAndCleanup(session, existing.get().getId());
                return AttachmentVO.from(existing.get());
            }

            finalObjectKey = storageService.promoteMergedObject(merged.objectKey(), session.getFileExt());
            deleteOnRollback(finalObjectKey);
            String attId = "att-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            DocAttachment attachment = DocAttachment.builder()
                    .id(attId)
                    .docId(session.getDocumentId())
                    .objectKey(finalObjectKey)
                    .fileName(session.getFileName())
                    .ext(session.getFileExt())
                    .mimeType(session.getMimeType())
                    .sizeBytes(merged.sizeBytes())
                    .sha256(merged.sha256Hex())
                    .kind(resolveKind(session.getFileExt()).getCode())
                    .description(session.getDescription())
                    .downloadCount(0)
                    .requiresAuth(resolveKind(session.getFileExt()) == AttachmentKind.ARCHIVE)
                    .build();

            if (!attachmentRepository.insertIfAbsent(attachment)) {
                Optional<DocAttachment> raced = attachmentRepository.findByDocIdAndSha256(
                        session.getDocumentId(), merged.sha256Hex(), session.getFileExt());
                storageService.delete(finalObjectKey);
                finalObjectKey = null;
                if (raced.isEmpty()) {
                    throw new BizException(ErrorCode.CONFLICT, "附件已存在但无法读取，请重试");
                }
                markCompletedAndCleanup(session, raced.get().getId());
                return AttachmentVO.from(raced.get());
            }

            markCompletedAndCleanup(session, attachment.getId());
            domainEventPublisher.publish(HonorActivityChangedEvent.forDocument(attachment.getDocId()));
            return AttachmentVO.from(attachment);
        } catch (RuntimeException ex) {
            if (finalObjectKey == null) {
                deleteStoredObject(merged.objectKey());
            } else if (!TransactionSynchronizationManager.isSynchronizationActive()) {
                deleteStoredObject(finalObjectKey);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelUpload(AuthenticatedUser principal, String uploadId) {
        UploadSession session = requireLockedSession(uploadId, principal);
        if (session.getStatus() != UploadStatus.COMPLETED) {
            requireWritableDocument(session.getDocumentId(), principal, false);
            if (session.getStatus() != UploadStatus.CANCELLED) {
                if (uploadRepository.updateStatus(session.getUploadId(), session.getUserId(), session.getDocumentId(),
                        UploadStatus.CANCELLED, session.getVersion()) <= 0) {
                    throw new BizException(ErrorCode.CONFLICT, "上传会话状态已变更，请重试");
                }
            }
        }
        uploadRepository.deleteChunks(session.getUploadId(), session.getUserId(), session.getDocumentId());
        cleanupUploadAfterCommit(session.getUploadId());
    }

    @Override
    public AttachmentAccessVO getForPreview(String attId, AuthenticatedUser currentUser) {
        DocAttachment att = requireAttachment(attId);
        requireAttachmentAccess(att, currentUser);
        AttachmentKind kind = AttachmentKind.fromCode(att.getKind());
        if (kind != AttachmentKind.PDF && kind != AttachmentKind.IMAGE) {
            throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_PREVIEW_NOT_SUPPORTED);
        }
        return toAccessVO(att);
    }

    @Override
    public AttachmentAccessVO getForDownload(String attId, AuthenticatedUser currentUser) {
        DocAttachment att = requireAttachment(attId);
        requireAttachmentAccess(att, currentUser);
        if (Boolean.TRUE.equals(att.getRequiresAuth()) && currentUser == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, AttachmentConstants.MSG_DOWNLOAD_AUTH_REQUIRED);
        }
        return toAccessVO(att);
    }

    private AttachmentAccessVO toAccessVO(DocAttachment attachment) {
        return AttachmentAccessVO.builder()
                .objectKey(attachment.getObjectKey())
                .fileName(attachment.getFileName())
                .mimeType(attachment.getMimeType())
                .sizeBytes(attachment.getSizeBytes())
                .sha256(attachment.getSha256())
                .requiresAuth(attachment.getRequiresAuth())
                .build();
    }

    @Override
    public InputStream openStream(String objectKey) {
        return storageService.load(objectKey);
    }

    @Override
    public InputStream openRangeStream(String objectKey, long offset, long length) {
        return storageService.loadRange(objectKey, offset, length);
    }

    @Override
    public void recordDownload(String attId) {
        attachmentRepository.incrementDownloadCount(attId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAttachment(String attId, AuthenticatedUser principal) {
        DocAttachment att = requireAttachment(attId);
        requireWritableDocument(att.getDocId(), principal, true);
        if (attachmentRepository.deleteById(attId) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, AttachmentConstants.MSG_ATT_NOT_FOUND);
        }
        documentTrashRepository.enqueueObjects(List.of(att.getObjectKey()));
        domainEventPublisher.publish(HonorActivityChangedEvent.forDocument(att.getDocId()));
    }

    private DocAttachment requireAttachment(String attId) {
        return attachmentRepository.findById(attId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, AttachmentConstants.MSG_ATT_NOT_FOUND));
    }

    private StudyDocument requireWritableDocument(String docId, AuthenticatedUser principal, boolean lock) {
        if (docId == null || docId.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先保存文档再操作附件");
        }
        String id = docId.trim();
        StudyDocument document = (lock ? documentRepository.findByIdForUpdate(id) : documentRepository.findById(id))
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, DocConstants.MSG_DOC_NOT_FOUND));
        if (!canManage(document, principal)) {
            throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DOC_FORBIDDEN);
        }
        return document;
    }

    private void requireAttachmentAccess(DocAttachment attachment, AuthenticatedUser principal) {
        String docId = attachment.getDocId();
        if (docId == null || docId.isBlank()) {
            throw new BizException(ErrorCode.NOT_FOUND, AttachmentConstants.MSG_ATT_NOT_FOUND);
        }
        StudyDocument document = documentRepository.findById(docId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, AttachmentConstants.MSG_ATT_NOT_FOUND));
        if (DocStatus.fromCode(document.getStatus()) == DocStatus.PUBLISHED || canManage(document, principal)) {
            return;
        }
        throw new BizException(principal == null ? ErrorCode.UNAUTHORIZED : ErrorCode.FORBIDDEN,
                DocConstants.MSG_DOC_FORBIDDEN);
    }

    private boolean canManage(StudyDocument document, AuthenticatedUser principal) {
        return principal != null && (document.getAuthorId().equals(principal.getUserId())
                || (principal.getRoles() != null && principal.getRoles().contains(RolePolicy.ADMIN)));
    }

    private void deleteOnRollback(String objectKey) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) deleteStoredObject(objectKey);
                }
            });
        }
    }

    private void deleteStoredObject(String objectKey) {
        try {
            storageService.delete(objectKey);
        } catch (RuntimeException ex) {
            log.warn("清理附件文件失败，存储键 {}", objectKey, ex);
        }
    }

    private UploadSession requireOwnedSession(String uploadId, AuthenticatedUser principal) {
        Optional<UploadSession> session = uploadRepository.findOwned(uploadId, principal.getUserId());
        if (session.isEmpty() && isAdministrator(principal)) {
            session = uploadRepository.findForUpdate(uploadId, principal.getUserId(), true);
        }
        return session.orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND,
                AttachmentConstants.MSG_UPLOAD_SESSION_NOT_FOUND));
    }

    private UploadSession requireLockedSession(String uploadId, AuthenticatedUser principal) {
        return uploadRepository.findForUpdate(uploadId, principal.getUserId(), isAdministrator(principal))
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND,
                        AttachmentConstants.MSG_UPLOAD_SESSION_NOT_FOUND));
    }

    private boolean isAdministrator(AuthenticatedUser principal) {
        return principal != null && principal.getRoles() != null
                && principal.getRoles().contains(RolePolicy.ADMIN);
    }

    private void requireAvailableSession(UploadSession session) {
        if (session.getStatus() == UploadStatus.CANCELLED || session.getStatus() == UploadStatus.EXPIRED
                || (session.getStatus() != UploadStatus.COMPLETED && isExpired(session))) {
            throw new BizException(ErrorCode.GONE, AttachmentConstants.MSG_UPLOAD_SESSION_GONE);
        }
    }

    private void requireActiveSession(UploadSession session) {
        requireAvailableSession(session);
        if (session.getStatus() == UploadStatus.COMPLETED) {
            throw new BizException(ErrorCode.GONE, AttachmentConstants.MSG_UPLOAD_SESSION_GONE);
        }
    }

    private boolean isExpired(UploadSession session) {
        return session.getExpiresAt() != null && !session.getExpiresAt().isAfter(LocalDateTime.now());
    }

    private void validateChunkIndex(UploadSession session, int chunkIndex) {
        if (chunkIndex < 0 || chunkIndex >= session.getTotalChunks()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "分片索引越界");
        }
    }

    private int expectedChunkSize(UploadSession session, int chunkIndex) {
        long offset = (long) session.getChunkSizeBytes() * chunkIndex;
        return (int) Math.min(session.getChunkSizeBytes(), session.getSizeBytes() - offset);
    }

    private StagedChunk stageChunk(InputStream source, int expectedBytes) {
        if (source == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传分片内容不能为空");
        }
        Path temporary = null;
        boolean success = false;
        try {
            temporary = Files.createTempFile("studyhub-chunk-", ".part");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long total = 0L;
            byte[] buffer = new byte[64 * 1024];
            try (InputStream in = source; OutputStream out = Files.newOutputStream(temporary)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (total + read > expectedBytes) {
                        throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_CHUNK_SIZE_MISMATCH);
                    }
                    out.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                    total += read;
                }
            }
            if (total != expectedBytes) {
                throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_CHUNK_SIZE_MISMATCH);
            }
            StagedChunk staged = new StagedChunk(temporary, total, HexFormat.of().formatHex(digest.digest()));
            success = true;
            return staged;
        } catch (IOException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "读取上传分片失败");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        } finally {
            if (!success && temporary != null) {
                deleteTemporaryFile(temporary);
            }
        }
    }

    private void deleteTemporaryFile(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            log.warn("删除上传临时文件失败");
        }
    }

    private void validateCompleteChunks(UploadSession session, List<UploadChunk> chunks) {
        if (chunks.size() != session.getTotalChunks()) {
            throw new BizException(ErrorCode.CONFLICT, AttachmentConstants.MSG_CHUNKS_INCOMPLETE);
        }
        long total = 0L;
        for (int i = 0; i < session.getTotalChunks(); i++) {
            UploadChunk chunk = chunks.get(i);
            int expected = expectedChunkSize(session, i);
            if (chunk.getChunkIndex() == null || chunk.getChunkIndex() != i
                    || chunk.getSizeBytes() == null || chunk.getSizeBytes() != expected) {
                throw new BizException(ErrorCode.CONFLICT, "分片元数据不完整或已损坏");
            }
            total += chunk.getSizeBytes();
        }
        if (total != session.getSizeBytes()) {
            throw new BizException(ErrorCode.CONFLICT, "分片总大小与初始化记录不符");
        }
    }

    private void validateStoredChunks(UploadSession session, List<UploadChunk> chunks) {
        for (UploadChunk chunk : chunks) {
            try (InputStream in = storageService.load(chunk.getObjectKey())) {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
                if (!HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(chunk.getSha256())) {
                    throw new BizException(ErrorCode.CONFLICT, "上传分片内容与校验记录不一致，请重新上传该分片");
                }
            } catch (IOException ex) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "读取上传分片失败");
            } catch (NoSuchAlgorithmException ex) {
                throw new IllegalStateException("SHA-256 unavailable", ex);
            }
        }
    }

    private void validateMergedObject(UploadSession session, StorageService.MergedObject merged) {
        if (merged.sizeBytes() != session.getSizeBytes()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "合并后文件大小与初始化记录不符");
        }
        if (!session.getSha256().isEmpty()
                && !session.getSha256().equalsIgnoreCase(merged.sha256Hex())) {
            throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_SHA256_MISMATCH);
        }
        byte[] header = storageService.readHeader(merged.objectKey(), 16);
        FileMagicValidator.validateMagicBytes(session.getFileExt(), header);
    }

    private DocAttachment requireCompletedAttachment(UploadSession session) {
        if (session.getCompletedAttachmentId() == null || session.getCompletedAttachmentId().isBlank()) {
            throw new BizException(ErrorCode.CONFLICT, "上传会话已完成但附件记录缺失");
        }
        DocAttachment attachment = requireAttachment(session.getCompletedAttachmentId());
        if (!session.getDocumentId().equals(attachment.getDocId())) {
            throw new BizException(ErrorCode.CONFLICT, "上传会话附件归属不一致");
        }
        return attachment;
    }

    private void markCompletedAndCleanup(UploadSession session, String attachmentId) {
        if (uploadRepository.markCompleted(session.getUploadId(), session.getUserId(), session.getDocumentId(),
                attachmentId, session.getVersion()) <= 0) {
            throw new BizException(ErrorCode.CONFLICT, "上传会话状态已变更，请重试");
        }
        uploadRepository.deleteChunks(session.getUploadId(), session.getUserId(), session.getDocumentId());
        cleanupUploadAfterCommit(session.getUploadId());
    }

    private void cleanupUploadAfterCommit(String uploadId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cleanupUpload(uploadId);
                }
            });
        } else {
            cleanupUpload(uploadId);
        }
    }

    private void cleanupUpload(String uploadId) {
        try {
            storageService.cleanupUpload(uploadId);
        } catch (RuntimeException ex) {
            log.warn("清理上传分片失败，uploadId={}", uploadId, ex.getClass().getSimpleName());
        }
    }

    private InitUploadResponse toInitResponse(UploadSession session) {
        List<UploadChunk> chunks = uploadRepository.findChunks(
                session.getUploadId(), session.getUserId(), session.getDocumentId());
        AttachmentVO attachment = null;
        long receivedBytes = chunks.stream().mapToLong(chunk -> chunk.getSizeBytes() == null ? 0L : chunk.getSizeBytes()).sum();
        if (session.getStatus() == UploadStatus.COMPLETED) {
            attachment = AttachmentVO.from(requireCompletedAttachment(session));
            if (chunks.isEmpty()) {
                receivedBytes = attachment.getSizeBytes() == null ? 0L : attachment.getSizeBytes();
            }
        }
        return InitUploadResponse.builder()
                .instantUpload(session.getStatus() == UploadStatus.COMPLETED)
                .uploadId(session.getUploadId())
                .chunkSizeBytes(session.getChunkSizeBytes())
                .totalChunks(session.getTotalChunks())
                .uploadedChunks(chunks.stream().map(UploadChunk::getChunkIndex).toList())
                .receivedBytes(receivedBytes)
                .expiresAt(session.getExpiresAt())
                .status(session.getStatus().name())
                .attachment(attachment)
                .build();
    }

    private UploadSession newUploadSession(Long userId, String docId, InitUploadRequest request, String ext,
                                           String sha256, UploadStatus status, String attachmentId,
                                           String idempotencyKey) {
        LocalDateTime now = LocalDateTime.now();
        return UploadSession.builder()
                .uploadId("upl-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16))
                .userId(userId)
                .documentId(docId)
                .fileName(request.getFileName().trim())
                .fileExt(ext)
                .sizeBytes(request.getSizeBytes())
                .sha256(sha256)
                .mimeType(resolveMimeType(ext, request.getMimeType()))
                .description(request.getDescription() == null ? "" : request.getDescription().trim())
                .chunkSizeBytes(AttachmentConstants.CHUNK_SIZE_BYTES)
                .totalChunks(calculateTotalChunks(request.getSizeBytes()))
                .status(status)
                .createdAt(now)
                .updatedAt(now)
                .expiresAt(now.plusSeconds(sessionTtlSeconds))
                .completedAttachmentId(attachmentId)
                .idempotencyKey(idempotencyKey)
                .version(0L)
                .build();
    }

    private int calculateTotalChunks(long sizeBytes) {
        return (int) Math.max(1L, (sizeBytes + AttachmentConstants.CHUNK_SIZE_BYTES - 1)
                / AttachmentConstants.CHUNK_SIZE_BYTES);
    }

    private String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        String normalized = idempotencyKey.trim();
        if (normalized.length() > 128) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Idempotency-Key 长度不能超过 128");
        }
        return normalized;
    }

    private String normalizeSha256(String sha256) {
        if (sha256 == null) {
            return "";
        }
        String normalized = sha256.trim().toLowerCase(Locale.ROOT);
        if (!normalized.isEmpty() && !normalized.matches("[0-9a-f]{64}")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "SHA-256 校验值格式无效");
        }
        return normalized;
    }

    private AttachmentKind resolveKind(String ext) {
        if (AttachmentConstants.IMAGE_EXTENSIONS.contains(ext)) {
            return AttachmentKind.IMAGE;
        }
        if (AttachmentConstants.PDF_EXTENSIONS.contains(ext)) {
            return AttachmentKind.PDF;
        }
        return AttachmentKind.ARCHIVE;
    }

    private long maxSizeForKind(AttachmentKind kind) {
        return switch (kind) {
            case IMAGE -> AttachmentConstants.MAX_IMAGE_BYTES;
            case PDF -> AttachmentConstants.MAX_PDF_BYTES;
            case ARCHIVE -> AttachmentConstants.MAX_ARCHIVE_BYTES;
        };
    }

    private String resolveMimeType(String ext, String fallback) {
        return switch (ext) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "webp" -> "image/webp";
            case "pdf" -> "application/pdf";
            case "zip" -> "application/zip";
            case "tar.gz", "tgz" -> "application/gzip";
            case "7z" -> "application/x-7z-compressed";
            default -> fallback == null || fallback.isBlank() ? "application/octet-stream" : fallback;
        };
    }

    private String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private record StagedChunk(Path path, long sizeBytes, String sha256) {
    }
}
