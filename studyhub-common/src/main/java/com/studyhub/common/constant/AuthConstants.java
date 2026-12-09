package com.studyhub.common.constant;

/**
 * 认证与会话相关常量定义。
 */
public final class AuthConstants {

    private AuthConstants() {
    }

    public static final String TOKEN_TYPE_BEARER = "Bearer";
    public static final String ROLE_PREFIX = "ROLE_";
    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_AUTHOR = "AUTHOR";
    public static final String ROLE_MEMBER = "MEMBER";
    public static final String ROLE_GUEST = "GUEST";
    public static final String DEFAULT_ROLE_MEMBER = ROLE_MEMBER;
    public static final String FALLBACK_ROLE_GUEST = ROLE_GUEST;
    public static final String DEFAULT_AVATAR_URL_PREFIX = "https://api.dicebear.com/9.x/avataaars/svg?seed=";
    public static final String DEFAULT_USER_TITLE = "StudyHub 新成员";
    public static final String EMPTY_JSON_ARRAY = "[]";
    public static final String DEVICE_WEB_REGISTER = "web-register";

    public static final String LOG_REASON_ACCOUNT_NOT_FOUND = "账号不存在";
    public static final String LOG_REASON_ACCOUNT_BANNED = "账号已被封禁";
    public static final String LOG_REASON_PASSWORD_MISMATCH = "密码校验失败";
    public static final String LOG_REASON_REGISTER_AUTO_LOGIN = "新用户注册自动登录";

    public static final String MSG_INVALID_CREDENTIALS = "账号或密码错误";
    public static final String MSG_ACCOUNT_BANNED_CONTACT_ADMIN = "账号已被封禁，请联系管理员";
    public static final String MSG_ACCOUNT_BANNED = "账号已被封禁";
    public static final String MSG_USERNAME_TAKEN = "用户名已被占用";
    public static final String MSG_EMAIL_REGISTERED = "该邮箱已注册";
    public static final String MSG_DEFAULT_ROLE_MISSING = "系统默认角色 " + ROLE_MEMBER + " 未初始化";
    public static final String MSG_REFRESH_TOKEN_INVALID = "Refresh Token 无效或已过期";
    public static final String MSG_TOKEN_TYPE_INVALID = "令牌类型错误";
    public static final String MSG_REFRESH_TOKEN_NOT_FOUND = "Refresh Token 不存在或已失效";
    public static final String MSG_REFRESH_TOKEN_REVOKED_OR_EXPIRED = "Refresh Token 已吊销或过期";
    public static final String MSG_USER_NOT_FOUND = "用户不存在";
    public static final String MSG_PASSWORD_CHANGED_RELOGIN = "密码已变更，请重新登录";
    public static final String MSG_OLD_PASSWORD_INCORRECT = "原密码不正确";
}
