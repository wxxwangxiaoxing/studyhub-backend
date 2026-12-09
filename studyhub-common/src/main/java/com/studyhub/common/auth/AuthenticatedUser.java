package com.studyhub.common.auth;

import java.time.Instant;
import java.util.List;

/**
 * 应用层可见的认证主体契约，不依赖具体安全框架。
 */
public interface AuthenticatedUser {

    Long getUserId();

    String getUsername();

    default String getJti() {
        return null;
    }

    default Instant getTokenExpiresAt() {
        return null;
    }

    List<String> getRoles();

    default List<String> getPermissions() {
        return List.of();
    }
}
