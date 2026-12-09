package com.studyhub.app.dto.attachment;

import com.studyhub.domain.enums.AttachmentKind;
import com.studyhub.domain.model.DocAttachment;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AttachmentVO {

    private String id;
    private String docId;
    private String fileName;
    private String ext;
    private String mimeType;
    private Long sizeBytes;
    private String sha256;
    private String kind;
    private String description;
    private Integer downloadCount;
    private Boolean requiresAuth;

    public static AttachmentVO from(DocAttachment attachment) {
        return builder()
                .id(attachment.getId())
                .docId(attachment.getDocId())
                .fileName(attachment.getFileName())
                .ext(attachment.getExt())
                .mimeType(attachment.getMimeType())
                .sizeBytes(attachment.getSizeBytes())
                .sha256(attachment.getSha256())
                .kind(AttachmentKind.fromCode(attachment.getKind()).name())
                .description(attachment.getDescription())
                .downloadCount(attachment.getDownloadCount())
                .requiresAuth(attachment.getRequiresAuth())
                .build();
    }
}
