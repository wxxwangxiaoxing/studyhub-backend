package com.studyhub.app.dto.doc;

import java.time.LocalDateTime;

/** 历史列表中的单条快照元数据。 */
public record DocumentRevisionSummaryVO(long revision, String title, String status, String origin,
                                        Long editorId, LocalDateTime savedAt) {
}
