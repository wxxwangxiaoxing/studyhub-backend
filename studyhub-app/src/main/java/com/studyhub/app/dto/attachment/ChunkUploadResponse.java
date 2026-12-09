package com.studyhub.app.dto.attachment;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ChunkUploadResponse {

    private String uploadId;
    private int chunkIndex;
    private boolean received;
    private boolean duplicate;
    private String sha256;
}
