package com.studyhub.domain.model;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 文档在一次保存后形成的不可变内容快照。 */
@Getter
@Setter
public class DocumentRevision {
    private String documentId;
    private long revision;
    private Long editorId;
    private String origin;
    private String title;
    private String summary;
    private String summarySource;
    private String category;
    private String tagsJson;
    private String contentMd;
    private int status;
    private LocalDateTime savedAt;
}
