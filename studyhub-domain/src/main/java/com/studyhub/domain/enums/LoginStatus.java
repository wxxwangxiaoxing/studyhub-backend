package com.studyhub.domain.enums;

import lombok.Getter;

/**
 * 登录结果枚举（对应 sys_login_log.status）。
 */
@Getter
public enum LoginStatus {

    SUCCESS(0, "成功"),
    FAILED(1, "失败");

    private final int code;
    private final String label;

    LoginStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }
}
