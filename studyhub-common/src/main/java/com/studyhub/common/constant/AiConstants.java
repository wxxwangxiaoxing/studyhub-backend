package com.studyhub.common.constant;

/**
 * AI 助手与智能体代理常量定义。
 */
public final class AiConstants {

    private AiConstants() {
    }

    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";
    public static final String DEFAULT_SESSION_TITLE = "新对话";
    public static final String DEFAULT_SCOPE = "ALL";

    public static final String MSG_SESSION_NOT_FOUND = "AI 会话不存在或无权访问";
    public static final String MSG_MESSAGE_NOT_FOUND = "AI 消息不存在或无权操作";
    public static final String MSG_INVALID_FEEDBACK = "无效的反馈类型（仅支持 0/1/2）";
    public static final String MSG_ORGANIZE_EXT_NOT_ALLOWED = "仅支持 .pdf / .md / .txt 格式资料整理";
}
