package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.DocumentTrashRepository;
import com.studyhub.infra.mapper.DocumentTrashMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class DocumentTrashRepositoryImpl implements DocumentTrashRepository {
    private final DocumentTrashMapper mapper;

    @Override
    public PageResult<StudyDocument> page(Long authorId, PageQuery query) {
        long total = mapper.count(authorId);
        List<StudyDocument> items = total == 0 ? List.of()
                : mapper.page(authorId, query.clampSize(), query.getOffset());
        return PageResult.of(items, total, query);
    }

    @Override
    public void moveToTrash(String id, Long operatorId, int retentionDays) {
        mapper.moveToTrash(id, operatorId, retentionDays);
    }

    @Override
    public boolean restore(String id, int status) {
        return mapper.restore(id, status) > 0;
    }

    @Override
    public void requestPurge(String id) {
        mapper.requestPurge(id);
    }

    @Override
    public boolean isPurgeDue(String id) {
        return mapper.isPurgeDue(id);
    }

    @Override
    public List<String> findPurgeDue(int limit) {
        return mapper.findPurgeDue(limit);
    }

    @Override
    public void deleteDerivedData(String id) {
        mapper.deleteComments(id);
        mapper.deleteReadLater(id);
        mapper.deleteSummaries(id);
    }

    @Override
    public void enqueueObjects(List<String> keys) {
        if (!keys.isEmpty()) mapper.enqueueObjects(keys);
    }

    @Override
    public List<PendingObject> dueObjects(int limit) {
        return mapper.dueObjects(limit);
    }

    @Override
    public void acknowledgeObject(String key) {
        mapper.acknowledgeObject(key);
    }

    @Override
    public void retryObject(PendingObject object, int delaySeconds) {
        mapper.retryObject(object, delaySeconds);
    }
}
