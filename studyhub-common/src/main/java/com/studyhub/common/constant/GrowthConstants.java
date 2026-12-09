package com.studyhub.common.constant;

/**
 * 个人成长域（签到、稍后阅读、荣誉墙、关注）常量定义。
 */
public final class GrowthConstants {

    private GrowthConstants() {
    }

    public static final int MAX_PINNED_BADGES = 3;
    public static final String BADGE_FIRST_DOC = "FIRST_DOC";
    public static final String BADGE_ATTACHMENT_SHARER = "ATTACHMENT_SHARER";
    public static final String BADGE_PROLIFIC_AUTHOR = "PROLIFIC_AUTHOR";
    public static final String BADGE_CIRCLE_PIONEER = "CIRCLE_PIONEER";
    public static final String BADGE_HELPFUL_MENTOR = "HELPFUL_MENTOR";
    public static final String BADGE_ESSENCE_CREATOR = "ESSENCE_CREATOR";
    public static final String BADGE_FIRST_APPLAUSE = "FIRST_APPLAUSE";
    public static final String BADGE_COMMUNITY_BUILDER = "COMMUNITY_BUILDER";
    public static final String EVENT_BADGE_GRANTED = "BADGE_GRANTED";
    public static final String ACTION_BADGE_GRANT = "BADGE_GRANT";

    public static final String MSG_INVALID_READ_LATER_KIND = "不支持的稍后阅读内容类型";
    public static final String MSG_BADGE_NOT_FOUND = "荣誉徽章不存在";
    public static final String MSG_TOO_MANY_PINNED_BADGES = "最多只能置顶佩戴 3 枚荣誉徽章";
    public static final String MSG_BADGE_NOT_UNLOCKED = "仅可佩戴已解锁的荣誉徽章";
    public static final String MSG_CANNOT_FOLLOW_SELF = "不能关注自己";
    public static final String MSG_TARGET_USER_NOT_FOUND = "目标用户不存在";
}
