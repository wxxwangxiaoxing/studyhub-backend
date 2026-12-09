package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 已接收的分片元数据（对应 upload_chunk）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UploadChunk {

    private String uploadId;
    private Integer chunkIndex;
    private Long sizeBytes;
    private String sha256;
    private String objectKey;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
