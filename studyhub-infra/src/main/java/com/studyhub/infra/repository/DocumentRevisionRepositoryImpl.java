package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.DocumentRevision;
import com.studyhub.domain.port.DocumentRevisionRepository;
import com.studyhub.infra.mapper.DocumentRevisionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class DocumentRevisionRepositoryImpl implements DocumentRevisionRepository {

    private final DocumentRevisionMapper mapper;

    @Override
    public void capture(String documentId, Long editorId, Origin origin) {
        if (mapper.capture(documentId, editorId, origin.name()) != 1) {
            throw new IllegalStateException("未能保存文档版本快照");
        }
    }

    @Override
    public PageResult<DocumentRevision> page(String documentId, PageQuery query) {
        long total = mapper.count(documentId);
        List<DocumentRevision> items = total == 0 ? List.of()
                : mapper.page(documentId, query.getOffset(), query.clampSize());
        return PageResult.of(items, total, query);
    }

    @Override
    public Optional<DocumentRevision> find(String documentId, long revision) {
        return Optional.ofNullable(mapper.find(documentId, revision));
    }

    @Override
    public void deleteByDocumentId(String documentId) {
        mapper.deleteByDocumentId(documentId);
    }
}
