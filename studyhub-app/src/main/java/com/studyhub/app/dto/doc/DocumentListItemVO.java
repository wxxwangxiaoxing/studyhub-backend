package com.studyhub.app.dto.doc;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class DocumentListItemVO {

    private String id;
    private Long authorId;
    private String authorName;
    private String authorAvatar;
    private String title;
    private String summary;
    private String category;
    private List<String> tags;
    private String status;
    private Boolean aiIndexed;
    private Integer viewCount;
    private Integer likeCount;
    private Integer commentCount;
    private Boolean isLiked;
    private Boolean isSaved;
    private LocalDateTime updatedAt;
}
