package com.studyhub.common.constant;

/**
 * 站内通知相关常量定义。
 */
public final class NotificationConstants {

    private NotificationConstants() {
    }

    public static final int PREVIEW_MAX_LENGTH = 120;

    public static final String EVENT_DOC_COMMENT = "DOC_COMMENT";
    public static final String EVENT_COMMENT_REPLY = "COMMENT_REPLY";
    public static final String EVENT_DOC_LIKED = "DOC_LIKED";
    public static final String EVENT_SYSTEM_NOTICE = "SYSTEM_NOTICE";
    public static final String EVENT_CREATOR_AUTO_UPGRADED = "CREATOR_AUTO_UPGRADED";
    public static final String EVENT_CREATOR_APPLICATION_APPROVED = "CREATOR_APPLICATION_APPROVED";
    public static final String EVENT_CREATOR_APPLICATION_REJECTED = "CREATOR_APPLICATION_REJECTED";

    public static final String MSG_NOTIFICATION_NOT_FOUND = "通知不存在或无权操作";
}
