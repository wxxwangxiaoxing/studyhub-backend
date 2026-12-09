package com.studyhub.app.dto.doc;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ReactionStateVO {

    private String docId;
    private Boolean isLiked;
    private Boolean isSaved;
    private Integer likeCount;
}
