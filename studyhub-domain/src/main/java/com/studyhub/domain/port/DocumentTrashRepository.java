package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.StudyDocument;

import java.util.List;

/** 回收站状态及待清理附件对象的持久化操作。 */
public interface DocumentTrashRepository {
    PageResult<StudyDocument> page(Long authorId, PageQuery query);
    void moveToTrash(String id, Long operatorId, int retentionDays);
    boolean restore(String id, int status);
    void requestPurge(String id);
    boolean isPurgeDue(String id);
    List<String> findPurgeDue(int limit);
    void deleteDerivedData(String id);
    void enqueueObjects(List<String> keys);
    List<PendingObject> dueObjects(int limit);
    void acknowledgeObject(String key);
    void retryObject(PendingObject object, int delaySeconds);

    record PendingObject(String objectKey, int attempts) { }
}
