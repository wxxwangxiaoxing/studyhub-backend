package com.studyhub.domain.enums;

import com.studyhub.common.constant.AuthConstants;

/**
 * 平台角色编码，与 sys_role.role_code 保持一致。
 */
public enum UserRole {

    ADMIN(AuthConstants.ROLE_ADMIN),
    AUTHOR(AuthConstants.ROLE_AUTHOR),
    MEMBER(AuthConstants.ROLE_MEMBER),
    GUEST(AuthConstants.ROLE_GUEST);

    private final String code;

    UserRole(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
