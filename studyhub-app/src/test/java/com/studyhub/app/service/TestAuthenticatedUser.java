package com.studyhub.app.service;

import com.studyhub.common.auth.AuthenticatedUser;

import java.time.Instant;
import java.util.List;

/**
 * 测试用认证主体。
 */
record TestAuthenticatedUser(Long userId, String username, String jti, Instant tokenExpiresAt,
                             List<String> roleCodes, List<String> permissions) implements AuthenticatedUser {

    @Override
    public Long getUserId() {
        return userId;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public String getJti() {
        return jti;
    }

    @Override
    public Instant getTokenExpiresAt() {
        return tokenExpiresAt;
    }

    @Override
    public List<String> getRoles() {
        return roleCodes;
    }
}
