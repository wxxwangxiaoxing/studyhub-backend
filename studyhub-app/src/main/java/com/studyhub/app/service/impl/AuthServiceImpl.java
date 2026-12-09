package com.studyhub.app.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.auth.AuthUserVO;
import com.studyhub.app.dto.auth.ChangePasswordRequest;
import com.studyhub.app.dto.auth.LoginLogVO;
import com.studyhub.app.dto.auth.LoginRequest;
import com.studyhub.app.dto.auth.RefreshTokenRequest;
import com.studyhub.app.dto.auth.RegisterRequest;
import com.studyhub.app.dto.auth.TokenResponse;
import com.studyhub.app.service.AuthService;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.constant.AuthConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.LoginStatus;
import com.studyhub.domain.enums.LoginType;
import com.studyhub.domain.enums.UserRole;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.domain.model.SysLoginLog;
import com.studyhub.domain.model.SysRefreshToken;
import com.studyhub.domain.model.SysRole;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.LoginLogRepository;
import com.studyhub.domain.port.RefreshTokenRepository;
import com.studyhub.domain.port.RoleRepository;
import com.studyhub.domain.port.TokenBlacklistService;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.infra.security.JwtProperties;
import com.studyhub.infra.security.JwtTokenProvider;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;

/**
 * 认证与双 Token 会话服务实现。
 */
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final LoginLogRepository loginLogRepository;
    private final TokenBlacklistService tokenBlacklistService;
    private final JwtTokenProvider jwtTokenProvider;
    private final JwtProperties jwtProperties;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(rollbackFor = Exception.class, noRollbackFor = BizException.class)
    public TokenResponse login(LoginRequest request, String clientIp, String userAgent) {
        SysUser user = userRepository.findByUsernameOrEmail(request.getAccount().trim()).orElse(null);
        if (user == null) {
            recordLoginLog(null, request.getAccount(), LoginType.PASSWORD, LoginStatus.FAILED,
                    AuthConstants.LOG_REASON_ACCOUNT_NOT_FOUND, clientIp, userAgent);
            throw new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_INVALID_CREDENTIALS);
        }

        user = userRepository.findByIdForUpdate(user.getId())
                .orElseThrow(() -> new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_INVALID_CREDENTIALS));
        if (Integer.valueOf(UserStatus.BANNED.getCode()).equals(user.getStatus())) {
            recordLoginLog(user.getId(), user.getUsername(), LoginType.PASSWORD, LoginStatus.FAILED,
                    AuthConstants.LOG_REASON_ACCOUNT_BANNED, clientIp, userAgent);
            throw new BizException(ErrorCode.FORBIDDEN, AuthConstants.MSG_ACCOUNT_BANNED_CONTACT_ADMIN);
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            recordLoginLog(user.getId(), user.getUsername(), LoginType.PASSWORD, LoginStatus.FAILED,
                    AuthConstants.LOG_REASON_PASSWORD_MISMATCH, clientIp, userAgent);
            throw new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_INVALID_CREDENTIALS);
        }

        LocalDateTime now = LocalDateTime.now();
        userRepository.updateLastLogin(user.getId(), now, clientIp);
        recordLoginLog(user.getId(), user.getUsername(), LoginType.PASSWORD, LoginStatus.SUCCESS,
                null, clientIp, userAgent);

        return issueTokenPair(user, request.getDeviceInfo(), clientIp);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TokenResponse register(RegisterRequest request, String clientIp, String userAgent) {
        String username = request.getUsername().trim();
        String email = request.getEmail().trim().toLowerCase();

        if (userRepository.existsByUsername(username)) {
            throw new BizException(ErrorCode.CONFLICT, AuthConstants.MSG_USERNAME_TAKEN);
        }
        if (userRepository.existsByEmail(email)) {
            throw new BizException(ErrorCode.CONFLICT, AuthConstants.MSG_EMAIL_REGISTERED);
        }

        SysRole memberRole = roleRepository.findByRoleCode(UserRole.MEMBER.getCode())
                .orElseThrow(() -> new BizException(ErrorCode.INTERNAL_ERROR, AuthConstants.MSG_DEFAULT_ROLE_MISSING));

        SysUser newUser = SysUser.builder()
                .username(username)
                .displayName(request.getDisplayName().trim())
                .email(email)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .status(UserStatus.ACTIVE.getCode())
                .avatar(AuthConstants.DEFAULT_AVATAR_URL_PREFIX + username)
                .title(AuthConstants.DEFAULT_USER_TITLE)
                .bio("")
                .interestsJson(AuthConstants.EMPTY_JSON_ARRAY)
                .twoFactorEnabled(false)
                .emailDigestEnabled(true)
                .streakDays(0)
                .build();

        userRepository.insert(newUser);
        roleRepository.replaceUserRoles(newUser.getId(), List.of(memberRole.getId()), newUser.getId());
        recordLoginLog(newUser.getId(), newUser.getUsername(), LoginType.PASSWORD, LoginStatus.SUCCESS,
                AuthConstants.LOG_REASON_REGISTER_AUTO_LOGIN, clientIp, userAgent);

        return issueTokenPair(newUser, AuthConstants.DEVICE_WEB_REGISTER, clientIp);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TokenResponse refresh(RefreshTokenRequest request, String clientIp, String userAgent) {
        JwtTokenProvider.ParsedJwt parsed;
        try {
            parsed = jwtTokenProvider.parseToken(request.getRefreshToken().trim());
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_REFRESH_TOKEN_INVALID);
        }

        if (!JwtTokenProvider.TOKEN_TYPE_REFRESH.equals(parsed.tokenType())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_TOKEN_TYPE_INVALID);
        }

        String tokenHash = JwtTokenProvider.sha256Hex(request.getRefreshToken().trim());
        SysRefreshToken stored = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_REFRESH_TOKEN_NOT_FOUND));

        LocalDateTime now = LocalDateTime.now();
        if (stored.getRevokedAt() != null || stored.getExpiresAt().isBefore(now)) {
            throw new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_REFRESH_TOKEN_REVOKED_OR_EXPIRED);
        }

        SysUser user = userRepository.findByIdForUpdate(stored.getUserId())
                .orElseThrow(() -> new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_USER_NOT_FOUND));

        if (Integer.valueOf(UserStatus.BANNED.getCode()).equals(user.getStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, AuthConstants.MSG_ACCOUNT_BANNED);
        }

        if (user.getPasswordUpdatedAt() != null) {
            Instant pwdChangedAt = user.getPasswordUpdatedAt().atZone(ZoneId.systemDefault()).toInstant();
            if (parsed.issuedAt().isBefore(pwdChangedAt)) {
                throw new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_PASSWORD_CHANGED_RELOGIN);
            }
        }

        if (refreshTokenRepository.revokeByJti(stored.getJti(), now) != 1) {
            throw new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_REFRESH_TOKEN_REVOKED_OR_EXPIRED);
        }
        recordLoginLog(user.getId(), user.getUsername(), LoginType.REFRESH_TOKEN, LoginStatus.SUCCESS,
                null, clientIp, userAgent);

        return issueTokenPair(user, request.getDeviceInfo(), clientIp);
    }

    @Override
    public void logout(AuthenticatedUser principal, String refreshToken) {
        LocalDateTime now = LocalDateTime.now();
        if (principal != null && principal.getJti() != null) {
            long remainingSeconds = Duration.between(Instant.now(), principal.getTokenExpiresAt()).getSeconds();
            if (remainingSeconds > 0) {
                tokenBlacklistService.blacklist(principal.getJti(), remainingSeconds);
            }
        }
        if (refreshToken != null && !refreshToken.isBlank()) {
            String hash = JwtTokenProvider.sha256Hex(refreshToken.trim());
            refreshTokenRepository.findByTokenHash(hash)
                    .ifPresent(stored -> refreshTokenRepository.revokeByJti(stored.getJti(), now));
        }
    }

    @Override
    public AuthUserVO getCurrentUser(Long userId) {
        SysUser user = userRepository.findById(userId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, AuthConstants.MSG_USER_NOT_FOUND));
        return buildUserVO(user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(AuthenticatedUser principal, ChangePasswordRequest request) {
        SysUser user = userRepository.findByIdForUpdate(principal.getUserId())
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, AuthConstants.MSG_USER_NOT_FOUND));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new BizException(ErrorCode.BAD_REQUEST, AuthConstants.MSG_OLD_PASSWORD_INCORRECT);
        }

        LocalDateTime now = LocalDateTime.now();
        userRepository.updatePassword(user.getId(), passwordEncoder.encode(request.getNewPassword()),
                now.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        refreshTokenRepository.revokeAllByUserId(user.getId(), now);

        long remainingSeconds = Duration.between(Instant.now(), principal.getTokenExpiresAt()).getSeconds();
        if (remainingSeconds > 0) {
            tokenBlacklistService.blacklist(principal.getJti(), remainingSeconds);
        }
    }

    @Override
    public PageResult<LoginLogVO> listMyLoginLogs(Long userId, PageQuery pageQuery) {
        PageResult<SysLoginLog> page = loginLogRepository.pageByUserId(userId, pageQuery);
        List<LoginLogVO> items = page.getItems().stream()
                .map(item -> LoginLogVO.builder()
                        .id(item.getId())
                        .username(item.getUsername())
                        .loginType(item.getLoginType())
                        .status(item.getStatus())
                        .failReason(item.getFailReason())
                        .clientIp(item.getClientIp())
                        .userAgent(item.getUserAgent())
                        .loginAt(item.getLoginAt())
                        .build())
                .toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    private TokenResponse issueTokenPair(SysUser user, String deviceInfo, String clientIp) {
        AuthUserVO userVO = buildUserVO(user);
        JwtTokenProvider.IssuedToken access = jwtTokenProvider.generateAccessToken(
                user.getId(), user.getUsername(), userVO.getRoles(), userVO.getPermissions(), user.getPasswordHash());
        JwtTokenProvider.IssuedToken refresh = jwtTokenProvider.generateRefreshToken(
                user.getId(), user.getUsername());

        SysRefreshToken refreshEntity = SysRefreshToken.builder()
                .userId(user.getId())
                .jti(refresh.jti())
                .tokenHash(JwtTokenProvider.sha256Hex(refresh.token()))
                .deviceInfo(deviceInfo == null ? "" : deviceInfo)
                .clientIp(clientIp == null ? "" : clientIp)
                .expiresAt(LocalDateTime.ofInstant(refresh.expiresAt(), ZoneId.systemDefault()))
                .build();
        refreshTokenRepository.insert(refreshEntity);

        return TokenResponse.builder()
                .accessToken(access.token())
                .refreshToken(refresh.token())
                .tokenType(AuthConstants.TOKEN_TYPE_BEARER)
                .expiresIn(jwtProperties.getAccessExpirationSeconds())
                .refreshExpiresIn(jwtProperties.getRefreshExpirationSeconds())
                .user(userVO)
                .build();
    }

    private AuthUserVO buildUserVO(SysUser user) {
        List<String> roleCodes = roleRepository.findRolesByUserId(user.getId()).stream()
                .map(SysRole::getRoleCode)
                .toList();
        List<String> permCodes = roleRepository.findPermCodesByUserId(user.getId());
        String primaryRole = roleCodes.isEmpty() ? UserRole.GUEST.getCode() : roleCodes.get(0);

        return AuthUserVO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .displayName(user.getDisplayName())
                .email(user.getEmail())
                .role(primaryRole)
                .roles(roleCodes)
                .permissions(permCodes)
                .status(user.getStatus())
                .avatar(user.getAvatar())
                .title(user.getTitle())
                .bio(user.getBio())
                .interests(parseInterests(user.getInterestsJson()))
                .streakDays(user.getStreakDays())
                .checkedInToday(LocalDate.now().equals(user.getLastCheckinDate()))
                .build();
    }

    private List<String> parseInterests(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private void recordLoginLog(Long userId,
                                String username,
                                LoginType type,
                                LoginStatus status,
                                String failReason,
                                String clientIp,
                                String userAgent) {
        SysLoginLog logEntity = SysLoginLog.builder()
                .userId(userId)
                .username(username == null ? "" : username)
                .loginType(type.getCode())
                .status(status.getCode())
                .failReason(failReason)
                .clientIp(clientIp == null ? "" : clientIp)
                .userAgent(userAgent == null ? "" : userAgent)
                .loginAt(LocalDateTime.now())
                .build();
        loginLogRepository.insert(logEntity);
    }
}
