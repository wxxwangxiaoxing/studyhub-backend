package com.studyhub.app.dto.attachment;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class InitUploadResponse {

    private boolean instantUpload;
    private String uploadId;
    private int chunkSizeBytes;
    private int totalChunks;
    private List<Integer> uploadedChunks;
    private long receivedBytes;
    private LocalDateTime expiresAt;
    private String status;
    private AttachmentVO attachment;
}
