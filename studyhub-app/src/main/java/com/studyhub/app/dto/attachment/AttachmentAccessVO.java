package com.studyhub.app.dto.attachment;

import lombok.Builder;
import lombok.Data;

/**
 * 附件流式访问元数据，仅在应用边界内部使用存储键。
 */
@Data
@Builder
public class AttachmentAccessVO {

    private String objectKey;
    private String fileName;
    private String mimeType;
    private Long sizeBytes;
    private String sha256;
    private Boolean requiresAuth;
}
