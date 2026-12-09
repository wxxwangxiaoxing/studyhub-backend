package com.studyhub.app.service;

import com.studyhub.app.dto.attachment.AttachmentAccessVO;
import com.studyhub.app.dto.attachment.AttachmentVO;
import com.studyhub.app.dto.attachment.ChunkUploadResponse;
import com.studyhub.app.dto.attachment.InitUploadRequest;
import com.studyhub.app.dto.attachment.InitUploadResponse;
import com.studyhub.app.dto.attachment.UploadImagesResponse;
import com.studyhub.app.dto.attachment.UploadStatusResponse;
import com.studyhub.common.auth.AuthenticatedUser;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;

/**
 * 附件安全上传、预览与断点续传下载服务接口。
 */
public interface AttachmentService {

    UploadImagesResponse uploadInlineImages(AuthenticatedUser principal, MultipartFile[] files, String docId);

    InitUploadResponse initChunkUpload(AuthenticatedUser principal, InitUploadRequest request);

    default InitUploadResponse initChunkUpload(AuthenticatedUser principal, InitUploadRequest request,
                                               String idempotencyKey) {
        return initChunkUpload(principal, request);
    }

    ChunkUploadResponse uploadChunk(AuthenticatedUser principal, String uploadId, int chunkIndex, InputStream chunkStream);

    default ChunkUploadResponse uploadChunk(AuthenticatedUser principal, String uploadId, int chunkIndex,
                                            InputStream chunkStream, String chunkSha256) {
        return uploadChunk(principal, uploadId, chunkIndex, chunkStream);
    }

    UploadStatusResponse getUploadStatus(AuthenticatedUser principal, String uploadId);

    AttachmentVO completeChunkUpload(AuthenticatedUser principal, String uploadId);

    void cancelUpload(AuthenticatedUser principal, String uploadId);

    AttachmentAccessVO getForPreview(String attId, AuthenticatedUser currentUser);

    AttachmentAccessVO getForDownload(String attId, AuthenticatedUser currentUser);

    InputStream openStream(String objectKey);

    InputStream openRangeStream(String objectKey, long offset, long length);

    void recordDownload(String attId);

    void deleteAttachment(String attId, AuthenticatedUser principal);
}
