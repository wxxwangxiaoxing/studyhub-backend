package com.studyhub.domain.event;

/** 通知已成功插入并提交，可向接收者实时推送。 */
public record NotificationCreatedEvent(
        String notificationId,
        Long recipientId,
        long unreadCount
) {
}
