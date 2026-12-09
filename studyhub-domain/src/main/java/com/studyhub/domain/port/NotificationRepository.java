package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.UserNotification;

import java.util.Map;

/**
 * 站内通知仓储接口。
 */
public interface NotificationRepository {

    /** @return 实际插入行数；唯一键冲突被忽略时返回 0。 */
    int insertIgnore(UserNotification notification);

    PageResult<UserNotification> pageByRecipient(Long recipientId,
                                                 Integer category,
                                                 boolean unreadOnly,
                                                 PageQuery pageQuery);

    long countUnreadTotal(Long recipientId);

    Map<Integer, Long> countUnreadGroupByCategory(Long recipientId);

    boolean markRead(String id, Long recipientId);

    int markAllRead(Long recipientId, Integer category);

    boolean deleteById(String id, Long recipientId);
}
