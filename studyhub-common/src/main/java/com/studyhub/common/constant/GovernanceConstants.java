package com.studyhub.common.constant;

/**
 * 举报风控、全站公告与安全审计常量定义。
 */
public final class GovernanceConstants {

    private GovernanceConstants() {
    }

    public static final String REPORT_ACTION_TAKEDOWN = "TAKEDOWN";
    public static final String REPORT_ACTION_WARN = "WARN";
    public static final String REPORT_ACTION_IGNORE = "IGNORE";
    public static final String ACTION_REPORT_RESOLVE = "REPORT_RESOLVE";
    public static final String ACTION_REPORT_IGNORE = "REPORT_IGNORE";
    public static final String ACTION_ANNOUNCEMENT_SAVE = "ANNOUNCEMENT_SAVE";

    public static final String MSG_REPORT_NOT_FOUND = "举报工单不存在";
    public static final String MSG_REPORT_ALREADY_HANDLED = "该举报工单已处理";
    public static final String MSG_INVALID_TARGET_TYPE = "不支持的举报目标类型";
    public static final String MSG_INVALID_REPORT_ACTION = "不支持的处置动作";
    public static final String MSG_ANNOUNCEMENT_NOT_FOUND = "公告不存在";
}
