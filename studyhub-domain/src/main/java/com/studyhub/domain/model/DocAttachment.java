package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 文档配套附件实体（对应 doc_attachment）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocAttachment {

    private String id;
    private String docId;
    private String objectKey;
    private String fileName;
    private String ext;
    private String mimeType;
    private Long sizeBytes;
    private String sha256;
    private Integer kind;
    private String description;
    private Integer downloadCount;
    private Boolean requiresAuth;
    private LocalDateTime createdAt;
}
