package com.studyhub.app.service;

import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.auth.ChangePasswordRequest;
import com.studyhub.app.dto.auth.LoginRequest;
import com.studyhub.app.dto.auth.RefreshTokenRequest;
import com.studyhub.app.dto.auth.RegisterRequest;
import com.studyhub.app.dto.auth.TokenResponse;
import com.studyhub.app.service.impl.AuthServiceImpl;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.domain.model.SysRefreshToken;
import com.studyhub.domain.model.SysRole;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.LoginLogRepository;
import com.studyhub.domain.port.RefreshTokenRepository;
import com.studyhub.domain.port.RoleRepository;
import com.studyhub.domain.port.TokenBlacklistService;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.infra.security.JwtProperties;
import com.studyhub.infra.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private LoginLogRepository loginLogRepository;
    @Mock
    private TokenBlacklistService tokenBlacklistService;

    private JwtTokenProvider jwtTokenProvider;
    private JwtProperties jwtProperties;
    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        jwtProperties = new JwtProperties();
        jwtProperties.setSecret("test-jwt-secret-at-least-32-bytes-long-123456");
        jwtProperties.setAccessExpirationSeconds(900);
        jwtProperties.setRefreshExpirationSeconds(604800);
        jwtTokenProvider = new JwtTokenProvider(jwtProperties);
        passwordEncoder = new BCryptPasswordEncoder();
        authService = new AuthServiceImpl(
                userRepository,
                roleRepository,
                refreshTokenRepository,
                loginLogRepository,
                tokenBlacklistService,
                jwtTokenProvider,
                jwtProperties,
                passwordEncoder,
                new ObjectMapper()
        );
    }

    @Test
    void loginSuccessIssuesDualTokensAndLogs() {
        SysUser user = SysUser.builder()
                .id(1L)
                .username("alice")
                .displayName("Alice")
                .email("alice@example.com")
                .passwordHash(passwordEncoder.encode("secret123"))
                .status(UserStatus.ACTIVE.getCode())
                .interestsJson("[\"Java\",\"Spring\"]")
                .streakDays(3)
                .build();
        SysRole memberRole = SysRole.builder().id(2L).roleCode(RolePolicy.MEMBER).roleName("成员").build();

        when(userRepository.findByUsernameOrEmail("alice")).thenReturn(Optional.of(user));
        when(userRepository.findByIdForUpdate(user.getId())).thenReturn(Optional.of(user));
        when(roleRepository.findRolesByUserId(1L)).thenReturn(List.of(memberRole));
        when(roleRepository.findPermCodesByUserId(1L)).thenReturn(List.of("doc:read"));

        LoginRequest req = new LoginRequest();
        req.setAccount("alice");
        req.setPassword("secret123");
        req.setDeviceInfo("Chrome");

        TokenResponse resp = authService.login(req, "127.0.0.1", "Mozilla/5.0");

        assertNotNull(resp.getAccessToken());
        assertNotNull(resp.getRefreshToken());
        assertEquals("Bearer", resp.getTokenType());
        assertEquals(RolePolicy.MEMBER, resp.getUser().getRole());
        verify(userRepository).updateLastLogin(eq(1L), any(LocalDateTime.class), eq("127.0.0.1"));
        verify(refreshTokenRepository).insert(any(SysRefreshToken.class));
        verify(loginLogRepository).insert(any());
    }

    @Test
    void accessCredentialVersionChangesWithPasswordHash() {
        String oldHash = passwordEncoder.encode("old-password");
        String newHash = passwordEncoder.encode("new-password");
        var oldToken = jwtTokenProvider.generateAccessToken(1L, "alice", List.of(), List.of(), oldHash);
        var newToken = jwtTokenProvider.generateAccessToken(1L, "alice", List.of(), List.of(), newHash);

        String oldVersion = jwtTokenProvider.parseToken(oldToken.token()).credentialVersion();
        String newVersion = jwtTokenProvider.parseToken(newToken.token()).credentialVersion();
        assertTrue(jwtTokenProvider.matchesCredentialVersion(oldVersion, oldHash));
        assertFalse(jwtTokenProvider.matchesCredentialVersion(oldVersion, newHash));
        assertTrue(jwtTokenProvider.matchesCredentialVersion(newVersion, newHash));
    }

    @Test
    void loginFailsForBannedUser() {
        SysUser banned = SysUser.builder()
                .id(2L)
                .username("bob")
                .passwordHash(passwordEncoder.encode("secret123"))
                .status(UserStatus.BANNED.getCode())
                .build();
        when(userRepository.findByUsernameOrEmail("bob")).thenReturn(Optional.of(banned));
        when(userRepository.findByIdForUpdate(banned.getId())).thenReturn(Optional.of(banned));

        LoginRequest req = new LoginRequest();
        req.setAccount("bob");
        req.setPassword("secret123");

        BizException ex = assertThrows(BizException.class, () -> authService.login(req, "127.0.0.1", "UA"));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(loginLogRepository).insert(any());
    }

    @Test
    void registerAssignsMemberRoleAndIssuesTokens() {
        when(userRepository.existsByUsername("charlie")).thenReturn(false);
        when(userRepository.existsByEmail("charlie@example.com")).thenReturn(false);
        SysRole memberRole = SysRole.builder().id(2L).roleCode(RolePolicy.MEMBER).build();
        when(roleRepository.findByRoleCode(RolePolicy.MEMBER)).thenReturn(Optional.of(memberRole));
        doAnswer(inv -> {
            SysUser u = inv.getArgument(0);
            u.setId(10L);
            return null;
        }).when(userRepository).insert(any(SysUser.class));
        when(roleRepository.findRolesByUserId(10L)).thenReturn(List.of(memberRole));
        when(roleRepository.findPermCodesByUserId(10L)).thenReturn(List.of("doc:read"));

        RegisterRequest req = new RegisterRequest();
        req.setUsername("charlie");
        req.setDisplayName("Charlie");
        req.setEmail("Charlie@Example.com");
        req.setPassword("pass1234");

        TokenResponse resp = authService.register(req, "10.0.0.1", "UA");

        assertNotNull(resp.getAccessToken());
        assertEquals("charlie", resp.getUser().getUsername());
        verify(roleRepository).replaceUserRoles(10L, List.of(2L), 10L);
    }

    @Test
    void refreshRotatesTokenAndRevokesOldJti() {
        JwtTokenProvider.IssuedToken issuedRefresh = jwtTokenProvider.generateRefreshToken(1L, "alice");
        String hash = JwtTokenProvider.sha256Hex(issuedRefresh.token());
        SysRefreshToken stored = SysRefreshToken.builder()
                .id(100L)
                .userId(1L)
                .jti(issuedRefresh.jti())
                .tokenHash(hash)
                .expiresAt(LocalDateTime.now().plusDays(1))
                .build();
        SysUser user = SysUser.builder()
                .id(1L)
                .username("alice")
                .displayName("Alice")
                .email("alice@example.com")
                .status(UserStatus.ACTIVE.getCode())
                .build();

        when(refreshTokenRepository.findByTokenHash(hash)).thenReturn(Optional.of(stored));
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(roleRepository.findRolesByUserId(1L)).thenReturn(List.of());
        when(roleRepository.findPermCodesByUserId(1L)).thenReturn(List.of());

        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken(issuedRefresh.token());
        req.setDeviceInfo("Safari");

        when(refreshTokenRepository.revokeByJti(eq(issuedRefresh.jti()), any(LocalDateTime.class))).thenReturn(1);
        TokenResponse resp = authService.refresh(req, "127.0.0.1", "UA");

        assertNotNull(resp.getAccessToken());
        verify(refreshTokenRepository).revokeByJti(eq(issuedRefresh.jti()), any(LocalDateTime.class));
        verify(refreshTokenRepository).insert(any(SysRefreshToken.class));

        when(refreshTokenRepository.revokeByJti(eq(issuedRefresh.jti()), any(LocalDateTime.class))).thenReturn(0);
        BizException rejected = assertThrows(BizException.class,
                () -> authService.refresh(req, "127.0.0.1", "UA"));
        assertEquals(ErrorCode.UNAUTHORIZED, rejected.getErrorCode());
        verify(refreshTokenRepository).insert(any(SysRefreshToken.class));
    }

    @Test
    void changePasswordRevokesAllRefreshTokensAndBlacklistsAccess() {
        SysUser user = SysUser.builder()
                .id(1L)
                .username("alice")
                .passwordHash(passwordEncoder.encode("oldPass123"))
                .build();
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));

        AuthenticatedUser principal = new TestAuthenticatedUser(
                1L, "alice", "jti-123", Instant.now().plusSeconds(300), List.of(RolePolicy.MEMBER), List.of()
        );
        ChangePasswordRequest req = new ChangePasswordRequest();
        req.setCurrentPassword("oldPass123");
        req.setNewPassword("newPass456");

        authService.changePassword(principal, req);

        verify(userRepository).updatePassword(eq(1L), any(String.class), any(LocalDateTime.class));
        verify(refreshTokenRepository).revokeAllByUserId(eq(1L), any(LocalDateTime.class));
        verify(tokenBlacklistService).blacklist(eq("jti-123"), anyLong());
    }

    @Test
    void logoutPropagatesBlacklistWriteFailure() {
        AuthenticatedUser principal = new TestAuthenticatedUser(
                1L, "alice", "jti-logout", Instant.now().plusSeconds(300), List.of(RolePolicy.MEMBER), List.of()
        );
        doThrow(new BizException(ErrorCode.SERVICE_UNAVAILABLE, "令牌撤销服务暂不可用"))
                .when(tokenBlacklistService).blacklist(eq("jti-logout"), anyLong());

        BizException exception = assertThrows(BizException.class,
                () -> authService.logout(principal, null));

        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, exception.getErrorCode());
        verify(refreshTokenRepository, never()).revokeByJti(any(), any());
    }

    @Test
    void changePasswordPropagatesBlacklistWriteFailureForTransactionRollback() {
        SysUser user = SysUser.builder()
                .id(1L)
                .username("alice")
                .passwordHash(passwordEncoder.encode("oldPass123"))
                .build();
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        AuthenticatedUser principal = new TestAuthenticatedUser(
                1L, "alice", "jti-password", Instant.now().plusSeconds(300), List.of(RolePolicy.MEMBER), List.of()
        );
        ChangePasswordRequest request = new ChangePasswordRequest();
        request.setCurrentPassword("oldPass123");
        request.setNewPassword("newPass456");
        doThrow(new BizException(ErrorCode.SERVICE_UNAVAILABLE, "令牌撤销服务暂不可用"))
                .when(tokenBlacklistService).blacklist(eq("jti-password"), anyLong());

        BizException exception = assertThrows(BizException.class,
                () -> authService.changePassword(principal, request));

        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, exception.getErrorCode());
        verify(tokenBlacklistService).blacklist(eq("jti-password"), anyLong());
    }
}
