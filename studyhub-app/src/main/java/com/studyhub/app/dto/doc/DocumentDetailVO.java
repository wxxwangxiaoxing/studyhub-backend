package com.studyhub.app.dto.doc;

import com.studyhub.app.dto.attachment.AttachmentVO;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class DocumentDetailVO {

    private String id;
    private Long authorId;
    private String authorName;
    private String authorAvatar;
    private String title;
    private String summary;
    private String aiSummary;
    private String contentMd;
    private String category;
    private List<String> tags;
    private List<AttachmentVO> attachments;
    private String status;
    private Boolean aiIndexed;
    private Integer viewCount;
    private Integer likeCount;
    private Integer commentCount;
    private Boolean isLiked;
    private Boolean isSaved;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
