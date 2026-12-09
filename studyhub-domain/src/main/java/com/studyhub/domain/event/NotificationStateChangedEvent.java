package com.studyhub.domain.event;

/** 通知已读或删除状态已提交，接收者需要同步最新未读数。 */
public record NotificationStateChangedEvent(
        Long recipientId,
        long unreadCount
) {
}
