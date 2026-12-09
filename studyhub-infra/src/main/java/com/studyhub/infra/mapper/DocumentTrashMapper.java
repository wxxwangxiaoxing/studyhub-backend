package com.studyhub.infra.mapper;

import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.DocumentTrashRepository.PendingObject;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface DocumentTrashMapper {
    long count(@Param("authorId") Long authorId);
    List<StudyDocument> page(@Param("authorId") Long authorId, @Param("limit") int limit,
                             @Param("offset") int offset);
    void moveToTrash(@Param("id") String id, @Param("operatorId") Long operatorId,
                     @Param("retentionDays") int retentionDays);
    int restore(@Param("id") String id, @Param("status") int status);
    void requestPurge(@Param("id") String id);
    boolean isPurgeDue(@Param("id") String id);
    List<String> findPurgeDue(@Param("limit") int limit);
    void deleteComments(@Param("id") String id);
    void deleteReadLater(@Param("id") String id);
    void deleteSummaries(@Param("id") String id);
    void enqueueObjects(@Param("keys") List<String> keys);
    List<PendingObject> dueObjects(@Param("limit") int limit);
    void acknowledgeObject(@Param("key") String key);
    void retryObject(@Param("object") PendingObject object, @Param("delaySeconds") int delaySeconds);
}
