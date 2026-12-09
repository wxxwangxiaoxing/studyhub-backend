package com.studyhub.common.constant;

/**
 * 学习圈子与话题常量定义。
 */
public final class CircleConstants {

    private CircleConstants() {
    }

    public static final String EVENT_CIRCLE_JOIN_REQUEST = "CIRCLE_JOIN_REQUEST";
    public static final String EVENT_CIRCLE_JOIN_APPROVED = "CIRCLE_JOIN_APPROVED";
    public static final String EVENT_CIRCLE_JOIN_REJECTED = "CIRCLE_JOIN_REJECTED";
    public static final String EVENT_TOPIC_PINNED = "TOPIC_PINNED";
    public static final String EVENT_TOPIC_REPLY = "TOPIC_REPLY";
    public static final String DEDUP_TOPIC_PIN_PREFIX = "TOPIC_PIN:";
    public static final String DEDUP_TOPIC_MOD_PREFIX = "TOPIC_MOD:";
    public static final String DEDUP_TOPIC_PIN_PATTERN = "TOPIC!_PIN:%";

    public static final String MSG_CIRCLE_NOT_FOUND = "学习圈子不存在";
    public static final String MSG_CIRCLE_ARCHIVED = "该学习圈子已归档";
    public static final String MSG_CIRCLE_FORBIDDEN = "仅圈主或管理员可执行此操作";
    public static final String MSG_CIRCLE_REQUIRES_APPROVAL = "该圈子已开启审批，请提交入圈申请";
    public static final String MSG_CIRCLE_PUBLIC_NO_REQUEST = "公开圈子可直接加入，无需提交申请";
    public static final String MSG_OWNER_CANNOT_LEAVE = "圈主不可直接退出圈子，请先移交圈主权限";
    public static final String MSG_ALREADY_JOINED = "你已是该圈子成员";
    public static final String MSG_PENDING_REQUEST_EXISTS = "已有待审批的入圈申请，请勿重复提交";
    public static final String MSG_JOIN_REQUEST_NOT_FOUND = "入圈申请不存在或已处理";
    public static final String MSG_NOT_CIRCLE_MEMBER = "请先加入该圈子后再发布话题";
    public static final String MSG_USER_MUTED = "当前账号处于禁言状态，禁止发布话题或评论";
    public static final String MSG_TOPIC_NOT_FOUND = "话题不存在";
    public static final String MSG_TOPIC_FORBIDDEN = "无权操作该话题";
    public static final String MSG_INVALID_POLICY = "无效的入圈策略";
    public static final String MSG_INVALID_TOPIC_KIND = "无效的话题类型";
}
