package com.studyhub.common.auth;

import com.studyhub.common.constant.AuthConstants;

import java.util.List;

/**
 * 角色判定策略，统一应用层权限语义。
 */
public final class RolePolicy {

    public static final String ADMIN = AuthConstants.ROLE_ADMIN;
    public static final String AUTHOR = AuthConstants.ROLE_AUTHOR;
    public static final String MEMBER = AuthConstants.ROLE_MEMBER;
    public static final String GUEST = AuthConstants.ROLE_GUEST;

    public static final String HAS_ADMIN = "hasRole('" + ADMIN + "')";
    public static final String HAS_AUTHOR_OR_ADMIN = "hasAnyRole('" + AUTHOR + "', '" + ADMIN + "')";
    public static final String HAS_MEMBER_OR_AUTHOR_OR_ADMIN =
            "hasAnyRole('" + MEMBER + "', '" + AUTHOR + "', '" + ADMIN + "')";

    private RolePolicy() {
    }

    public static boolean isAdmin(AuthenticatedUser user) {
        return user != null && hasRole(user, ADMIN);
    }

    public static boolean isAuthorOrAdmin(AuthenticatedUser user) {
        return user != null && (hasRole(user, AUTHOR) || hasRole(user, ADMIN));
    }

    public static boolean isAuthorOrAdmin(List<String> roles) {
        return roles != null && (roles.contains(AUTHOR) || roles.contains(ADMIN));
    }

    public static boolean hasRole(AuthenticatedUser user, String role) {
        return user != null && user.getRoles() != null && user.getRoles().contains(role);
    }
}
