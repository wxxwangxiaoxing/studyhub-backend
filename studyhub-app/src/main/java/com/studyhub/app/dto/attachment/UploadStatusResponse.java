package com.studyhub.app.dto.attachment;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class UploadStatusResponse {

    private String uploadId;
    private int totalChunks;
    private List<Integer> uploadedChunks;
    private long receivedBytes;
    private long totalBytes;
    private LocalDateTime expiresAt;
    private String status;
}
