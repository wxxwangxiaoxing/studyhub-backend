package com.studyhub.domain.enums;

import lombok.Getter;

/**
 * 登录方式枚举（对应 sys_login_log.login_type）。
 */
@Getter
public enum LoginType {

    PASSWORD(0, "密码登录"),
    GITHUB_OAUTH(1, "GitHub OAuth"),
    REFRESH_TOKEN(2, "RefreshToken续期");

    private final int code;
    private final String label;

    LoginType(int code, String label) {
        this.code = code;
        this.label = label;
    }
}
