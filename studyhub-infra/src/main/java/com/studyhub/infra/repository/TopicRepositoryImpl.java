package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.CircleTopic;
import com.studyhub.domain.port.TopicRepository;
import com.studyhub.infra.mapper.CircleTopicMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class TopicRepositoryImpl implements TopicRepository {

    private final CircleTopicMapper circleTopicMapper;

    @Override
    public PageResult<CircleTopic> pageTopics(String circleId, Integer kind, boolean essenceOnly, PageQuery pageQuery) {
        int page = pageQuery.clampPage();
        int size = pageQuery.clampSize();
        long total = circleTopicMapper.countTopics(circleId, kind, essenceOnly);
        if (total == 0) {
            return PageResult.of(Collections.emptyList(), 0L, page, size);
        }
        List<CircleTopic> items = circleTopicMapper.selectTopics(
                circleId, kind, essenceOnly, pageQuery.getOffset(), size);
        return PageResult.of(items, total, page, size);
    }

    @Override
    public List<CircleTopic> listByCircle(String circleId) {
        return circleTopicMapper.selectByCircle(circleId);
    }

    @Override
    public Optional<CircleTopic> findById(String id) {
        return Optional.ofNullable(circleTopicMapper.selectById(id));
    }

    @Override
    public void insert(CircleTopic topic) {
        circleTopicMapper.insert(topic);
    }

    @Override
    public void updateModeration(String id, boolean isPinned, boolean isEssence) {
        circleTopicMapper.updateModeration(id, isPinned, isEssence);
    }

    @Override
    public Optional<CircleTopic> findByIdForUpdate(String id) {
        return Optional.ofNullable(circleTopicMapper.selectByIdForUpdate(id));
    }

    @Override
    public void deleteById(String id) {
        circleTopicMapper.deleteById(id);
    }

    @Override
    public void clearRelatedDocId(String docId) {
        circleTopicMapper.clearRelatedDocId(docId);
    }

    @Override
    public void adjustReplyCount(String id, int delta) {
        circleTopicMapper.adjustReplyCount(id, delta);
    }
}
