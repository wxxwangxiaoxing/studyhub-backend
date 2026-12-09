package com.studyhub.app.dto.doc;

import java.time.Instant;

/** 回收站列表只返回管理所需的元数据。 */
public record TrashedDocumentVO(String id, Long authorId, String title, String previousStatus,
                               String currentStatus, Instant deletedAt, Instant purgeAt, boolean canManage) {
}
