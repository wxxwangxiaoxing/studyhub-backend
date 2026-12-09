package com.studyhub.domain.port;

import com.studyhub.domain.model.DocAttachment;

import java.util.List;
import java.util.Optional;

/**
 * 文档附件仓储接口。
 */
public interface AttachmentRepository {

    Optional<DocAttachment> findById(String id);

    Optional<DocAttachment> findByDocIdAndSha256(String docId, String sha256, String ext);

    List<DocAttachment> findByDocId(String docId);

    void insert(DocAttachment attachment);

    boolean insertIfAbsent(DocAttachment attachment);

    void incrementDownloadCount(String id);

    int deleteById(String id);

    void deleteByDocId(String docId);
}
