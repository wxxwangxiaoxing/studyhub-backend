package com.studyhub.app.service;

import com.studyhub.app.dto.notification.NotificationQueryRequest;
import com.studyhub.app.dto.notification.NotificationVO;
import com.studyhub.app.dto.notification.UnreadCountVO;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.enums.NotificationCategory;

/**
 * 站内通知服务接口。
 */
public interface NotificationService {

    void sendNotification(Long recipientId,
                          Long actorId,
                          NotificationCategory category,
                          String eventType,
                          String title,
                          String contentPreview,
                          String targetRoute,
                          String dedupKey);

    UnreadCountVO getUnreadCount(Long userId);

    PageResult<NotificationVO> listNotifications(Long userId, NotificationQueryRequest query);

    void markRead(Long userId, String notificationId);

    int markAllRead(Long userId, String category);

    void deleteNotification(Long userId, String notificationId);
}
