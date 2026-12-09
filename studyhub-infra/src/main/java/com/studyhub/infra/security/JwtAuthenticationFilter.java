package com.studyhub.infra.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.domain.model.SysRole;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.RoleRepository;
import com.studyhub.domain.port.TokenBlacklistService;
import com.studyhub.domain.port.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 无状态 JWT 认证过滤器。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    static final RequestAttributeSecurityContextRepository REQUEST_CONTEXT =
            new RequestAttributeSecurityContextRepository();
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklistService tokenBlacklistService;
    private final ObjectProvider<UserRepository> userRepositoryProvider;
    private final ObjectProvider<RoleRepository> roleRepositoryProvider;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            String token = header.substring(BEARER_PREFIX.length()).trim();
            if (!token.isEmpty()) {
                try {
                    JwtTokenProvider.ParsedJwt parsed = jwtTokenProvider.parseToken(token);
                    if (JwtTokenProvider.TOKEN_TYPE_ACCESS.equals(parsed.tokenType())
                            && !tokenBlacklistService.isBlacklisted(parsed.jti())) {
                        AuthUserPrincipal principal = new AuthUserPrincipal(
                                parsed.userId(),
                                parsed.username(),
                                parsed.jti(),
                                parsed.expiresAt(),
                                parsed.roles(),
                                parsed.permissions()
                        );
                        UserRepository userRepository = userRepositoryProvider.getIfAvailable();
                        RoleRepository roleRepository = roleRepositoryProvider.getIfAvailable();
                        if (userRepository != null && roleRepository != null) {
                            SysUser user = userRepository.findById(parsed.userId())
                                    .orElseThrow(() -> new IllegalArgumentException("用户不存在"));
                            if (Integer.valueOf(UserStatus.BANNED.getCode()).equals(user.getStatus())) {
                                throw new IllegalArgumentException("账号已封禁");
                            }
                            String credentialVersion = parsed.credentialVersion();
                            if (user.getPasswordUpdatedAt() != null
                                    && !jwtTokenProvider.matchesCredentialVersion(credentialVersion, user.getPasswordHash())) {
                                throw new IllegalArgumentException("Access token predates credential change");
                            }
                            List<String> roles = roleRepository.findRolesByUserId(user.getId()).stream()
                                    .map(SysRole::getRoleCode).toList();
                            principal = new AuthUserPrincipal(user.getId(), user.getUsername(), parsed.jti(),
                                    parsed.expiresAt(), roles, roleRepository.findPermCodesByUserId(user.getId()),
                                    credentialVersion);
                        }
                        UsernamePasswordAuthenticationToken authentication =
                                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
                        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        var context = SecurityContextHolder.getContext();
                        context.setAuthentication(authentication);
                        // 将已认证身份保留到同一次请求的 SSE 异步派发。
                        REQUEST_CONTEXT.saveContext(context, request, response);
                    }
                } catch (BizException ex) {
                    SecurityContextHolder.clearContext();
                    if (ex.getErrorCode() == ErrorCode.SERVICE_UNAVAILABLE) {
                        SecurityResponseUtils.write(response, objectMapper, ex.getErrorCode(), ex.getMessage(), null);
                        return;
                    }
                    log.debug("Rejected JWT token on {}: {}", request.getRequestURI(), ex.getMessage());
                } catch (JwtException | IllegalArgumentException ex) {
                    log.debug("Invalid JWT token on {}: {}", request.getRequestURI(), ex.getMessage());
                    SecurityContextHolder.clearContext();
                }
            }
        }
        filterChain.doFilter(request, response);
    }
}
