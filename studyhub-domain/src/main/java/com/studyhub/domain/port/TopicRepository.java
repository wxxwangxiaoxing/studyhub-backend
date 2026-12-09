package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.CircleTopic;

import java.util.List;
import java.util.Optional;

/**
 * 圈子话题仓储接口。
 */
public interface TopicRepository {

    PageResult<CircleTopic> pageTopics(String circleId, Integer kind, boolean essenceOnly, PageQuery pageQuery);

    List<CircleTopic> listByCircle(String circleId);

    Optional<CircleTopic> findById(String id);

    void insert(CircleTopic topic);

    void updateModeration(String id, boolean isPinned, boolean isEssence);

    Optional<CircleTopic> findByIdForUpdate(String id);

    void deleteById(String id);

    void clearRelatedDocId(String docId);

    void adjustReplyCount(String id, int delta);
}
