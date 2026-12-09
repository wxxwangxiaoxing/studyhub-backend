package com.studyhub.domain.model;

import com.studyhub.domain.enums.UploadStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 持久化分片上传会话（对应 upload_session）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UploadSession {

    private String uploadId;
    private Long userId;
    private String documentId;
    private String fileName;
    private String fileExt;
    private Long sizeBytes;
    private String sha256;
    private String mimeType;
    private String description;
    private Integer chunkSizeBytes;
    private Integer totalChunks;
    private UploadStatus status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime expiresAt;
    private String completedAttachmentId;
    private String idempotencyKey;
    private Long version;
}
