package com.studyhub.app.controller;

import com.studyhub.app.dto.auth.AuthUserVO;
import com.studyhub.app.dto.auth.ChangePasswordRequest;
import com.studyhub.app.dto.auth.LoginLogVO;
import com.studyhub.app.dto.auth.LoginRequest;
import com.studyhub.app.dto.auth.LogoutRequest;
import com.studyhub.app.dto.auth.RefreshTokenRequest;
import com.studyhub.app.dto.auth.RegisterRequest;
import com.studyhub.app.dto.auth.TokenResponse;
import com.studyhub.app.util.HttpServletRequestUtils;
import com.studyhub.app.service.AuthService;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.constant.AuthConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.infra.security.AuthCookieProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证与双 Token 会话接口。
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    public static final String REFRESH_TOKEN_COOKIE = "studyhub_refresh_token";

    private final AuthService authService;
    private final AuthCookieProperties authCookieProperties;

    @PostMapping("/login")
    public Result<TokenResponse> login(@Valid @RequestBody LoginRequest request,
                                       HttpServletRequest httpRequest,
                                       HttpServletResponse response) {
        TokenResponse token = authService.login(request, HttpServletRequestUtils.resolveClientIp(httpRequest), resolveUserAgent(httpRequest));
        writeRefreshCookie(response, token.getRefreshToken(), token.getRefreshExpiresIn());
        return Result.ok(token);
    }

    @PostMapping("/register")
    public Result<TokenResponse> register(@Valid @RequestBody RegisterRequest request,
                                          HttpServletRequest httpRequest,
                                          HttpServletResponse response) {
        TokenResponse token = authService.register(request, HttpServletRequestUtils.resolveClientIp(httpRequest), resolveUserAgent(httpRequest));
        writeRefreshCookie(response, token.getRefreshToken(), token.getRefreshExpiresIn());
        return Result.ok(token);
    }

    @PostMapping("/refresh")
    public Result<TokenResponse> refresh(@Valid @RequestBody(required = false) RefreshTokenRequest request,
                                         HttpServletRequest httpRequest,
                                         HttpServletResponse response) {
        String refreshToken = request == null ? null : request.getRefreshToken();
        if (refreshToken == null || refreshToken.isBlank()) {
            refreshToken = readRefreshCookie(httpRequest);
        }
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BizException(ErrorCode.UNAUTHORIZED, AuthConstants.MSG_REFRESH_TOKEN_INVALID);
        }
        if (request == null) {
            request = new RefreshTokenRequest();
        }
        request.setRefreshToken(refreshToken);
        TokenResponse token = authService.refresh(request, HttpServletRequestUtils.resolveClientIp(httpRequest), resolveUserAgent(httpRequest));
        writeRefreshCookie(response, token.getRefreshToken(), token.getRefreshExpiresIn());
        return Result.ok(token);
    }

    @PostMapping("/logout")
    public Result<Void> logout(@AuthenticationPrincipal AuthenticatedUser principal,
                               @RequestBody(required = false) LogoutRequest request,
                               HttpServletRequest httpRequest,
                               HttpServletResponse response) {
        String refreshToken = request == null ? null : request.getRefreshToken();
        if (refreshToken == null || refreshToken.isBlank()) {
            refreshToken = readRefreshCookie(httpRequest);
        }
        authService.logout(principal, refreshToken);
        clearRefreshCookie(response);
        return Result.ok();
    }

    @GetMapping("/me")
    public Result<AuthUserVO> me(@AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(authService.getCurrentUser(principal.getUserId()));
    }

    @PutMapping("/password")
    public Result<Void> changePassword(@AuthenticationPrincipal AuthenticatedUser principal,
                                       @Valid @RequestBody ChangePasswordRequest request,
                                       HttpServletResponse response) {
        authService.changePassword(principal, request);
        clearRefreshCookie(response);
        return Result.ok();
    }

    @GetMapping("/login-logs")
    public Result<PageResult<LoginLogVO>> loginLogs(@AuthenticationPrincipal AuthenticatedUser principal,
                                                    PageQuery pageQuery) {
        return Result.ok(authService.listMyLoginLogs(principal.getUserId(), pageQuery));
    }

    private void writeRefreshCookie(HttpServletResponse response, String token, long maxAgeSeconds) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_TOKEN_COOKIE, token)
                .httpOnly(true)
                .secure(authCookieProperties.isCookieSecure())
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(maxAgeSeconds)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_TOKEN_COOKIE, "")
                .httpOnly(true)
                .secure(authCookieProperties.isCookieSecure())
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String readRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (REFRESH_TOKEN_COOKIE.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }


    private String resolveUserAgent(HttpServletRequest request) {
        String ua = request.getHeader(HttpHeaders.USER_AGENT);
        if (ua == null) {
            return "";
        }
        return ua.length() > 255 ? ua.substring(0, 255) : ua;
    }
}
