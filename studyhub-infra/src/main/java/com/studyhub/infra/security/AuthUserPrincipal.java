package com.studyhub.infra.security;

import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.constant.AuthConstants;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 当前登录认证主体（写入 SecurityContext）。
 */
@Getter
public class AuthUserPrincipal implements AuthenticatedUser, UserDetails {

    private final Long userId;
    private final String username;
    private final String jti;
    private final Instant tokenExpiresAt;
    private final List<String> roles;
    private final List<String> permissions;
    private final String credentialVersion;
    private final Collection<? extends GrantedAuthority> authorities;

    public AuthUserPrincipal(Long userId,
                             String username,
                             String jti,
                             Instant tokenExpiresAt,
                             List<String> roles,
                             List<String> permissions) {
        this(userId, username, jti, tokenExpiresAt, roles, permissions, null);
    }

    public AuthUserPrincipal(Long userId, String username, String jti, Instant tokenExpiresAt,
                             List<String> roles, List<String> permissions, String credentialVersion) {
        this.credentialVersion = credentialVersion;
        this.userId = userId;
        this.username = username;
        this.jti = jti;
        this.tokenExpiresAt = tokenExpiresAt;
        this.roles = roles;
        this.permissions = permissions;

        Set<GrantedAuthority> authSet = new LinkedHashSet<>();
        if (roles != null) {
            for (String role : roles) {
                authSet.add(new SimpleGrantedAuthority(AuthConstants.ROLE_PREFIX + role));
            }
        }
        if (permissions != null) {
            for (String perm : permissions) {
                authSet.add(new SimpleGrantedAuthority(perm));
            }
        }
        this.authorities = authSet;
    }

    @Override
    public String getPassword() {
        return "";
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
