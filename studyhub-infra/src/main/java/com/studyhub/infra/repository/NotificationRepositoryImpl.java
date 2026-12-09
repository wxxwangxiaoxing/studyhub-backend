package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.UserNotification;
import com.studyhub.domain.port.NotificationRepository;
import com.studyhub.infra.mapper.UserNotificationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class NotificationRepositoryImpl implements NotificationRepository {

    private final UserNotificationMapper userNotificationMapper;

    @Override
    public int insertIgnore(UserNotification notification) {
        return userNotificationMapper.insertIgnore(notification);
    }

    @Override
    public PageResult<UserNotification> pageByRecipient(Long recipientId,
                                                        Integer category,
                                                        boolean unreadOnly,
                                                        PageQuery pageQuery) {
        int page = pageQuery.clampPage();
        int size = pageQuery.clampSize();
        long total = userNotificationMapper.countByRecipient(recipientId, category, unreadOnly);
        if (total == 0) {
            return PageResult.of(Collections.emptyList(), 0L, page, size);
        }
        List<UserNotification> items = userNotificationMapper.selectPageByRecipient(
                recipientId, category, unreadOnly, pageQuery.getOffset(), size);
        return PageResult.of(items, total, page, size);
    }

    @Override
    public long countUnreadTotal(Long recipientId) {
        return userNotificationMapper.countUnreadTotal(recipientId);
    }

    @Override
    public Map<Integer, Long> countUnreadGroupByCategory(Long recipientId) {
        List<Map<String, Object>> rows = userNotificationMapper.countUnreadGroupByCategory(recipientId);
        Map<Integer, Long> result = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Object catObj = row.get("category");
            Object cntObj = row.get("cnt");
            if (catObj instanceof Number catNum && cntObj instanceof Number cntNum) {
                result.put(catNum.intValue(), cntNum.longValue());
            }
        }
        return result;
    }

    @Override
    public boolean markRead(String id, Long recipientId) {
        return userNotificationMapper.markRead(id, recipientId) > 0;
    }

    @Override
    public int markAllRead(Long recipientId, Integer category) {
        return userNotificationMapper.markAllRead(recipientId, category);
    }

    @Override
    public boolean deleteById(String id, Long recipientId) {
        return userNotificationMapper.deleteById(id, recipientId) > 0;
    }
}
