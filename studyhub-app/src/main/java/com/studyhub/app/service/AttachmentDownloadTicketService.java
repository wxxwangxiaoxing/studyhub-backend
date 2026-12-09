package com.studyhub.app.service;

import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.domain.model.SysRole;
import com.studyhub.domain.port.RoleRepository;
import com.studyhub.domain.port.TokenBlacklistService;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.infra.security.AuthCookieProperties;
import com.studyhub.infra.security.AuthUserPrincipal;
import com.studyhub.infra.security.JwtTokenProvider;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 为同源浏览器下载签发单附件凭证，并在每次请求时恢复当前用户身份。
 */
@Service
@RequiredArgsConstructor
public class AttachmentDownloadTicketService {

    public static final String COOKIE_NAME = "studyhub_attachment_download";
    private static final long MAX_AGE_SECONDS = 15 * 60L;

    private final AttachmentService attachments;
    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklistService tokenBlacklistService;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final AuthCookieProperties authCookieProperties;

    /** 检查当前下载权限，并将凭证有效期限制在 Access Token 有效期内。 */
    public ResponseCookie issue(String attachmentId, AuthenticatedUser principal) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        if (principal == null || principal.getJti() == null || principal.getTokenExpiresAt() == null
                || !principal.getTokenExpiresAt().isAfter(now)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        attachments.getForDownload(attachmentId, principal);

        Instant maxExpiry = now.plusSeconds(MAX_AGE_SECONDS);
        Instant expiresAt = principal.getTokenExpiresAt().isBefore(maxExpiry)
                ? principal.getTokenExpiresAt() : maxExpiry;
        String ticket = jwtTokenProvider.generateAttachmentDownloadToken(
                principal.getUserId(), principal.getJti(), attachmentId, expiresAt,
                principal instanceof AuthUserPrincipal auth ? auth.getCredentialVersion() : null);
        return ResponseCookie.from(COOKIE_NAME, ticket)
                .httpOnly(true)
                .secure(authCookieProperties.isCookieSecure())
                .sameSite("Strict")
                .path("/api/v1/attachments/" + UriUtils.encodePathSegment(attachmentId, StandardCharsets.UTF_8)
                        + "/download")
                .maxAge(now.until(expiresAt, ChronoUnit.SECONDS))
                .build();
    }

    /**
     * 复核下载凭证和原登录状态。无有效身份时按匿名访问交由附件服务鉴权。
     */
    public AuthenticatedUser resolveUser(String attachmentId, String ticket) {
        if (ticket == null || ticket.isBlank()) {
            return null;
        }
        JwtTokenProvider.AttachmentDownloadToken parsed;
        try {
            parsed = jwtTokenProvider.parseAttachmentDownloadToken(ticket, attachmentId);
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
        if (tokenBlacklistService.isBlacklisted(parsed.accessTokenId())) {
            return null;
        }
        return userRepository.findById(parsed.userId())
                .filter(user -> !Integer.valueOf(UserStatus.BANNED.getCode()).equals(user.getStatus()))
                .filter(user -> user.getPasswordUpdatedAt() == null
                        || jwtTokenProvider.matchesCredentialVersion(parsed.credentialVersion(), user.getPasswordHash()))
                .map(user -> new AuthUserPrincipal(user.getId(), user.getUsername(), parsed.accessTokenId(),
                        null, roleRepository.findRolesByUserId(user.getId()).stream()
                                .map(SysRole::getRoleCode).toList(), List.of()))
                .orElse(null);
    }
}
