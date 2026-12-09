package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.DocumentRevision;

import java.util.Optional;

/** 文档快照的内部持久化契约。 */
public interface DocumentRevisionRepository {

    enum Origin { SAVE, RESTORE }

    void capture(String documentId, Long editorId, Origin origin);

    PageResult<DocumentRevision> page(String documentId, PageQuery query);

    Optional<DocumentRevision> find(String documentId, long revision);

    void deleteByDocumentId(String documentId);
}
