package com.studyhub.app.service;

import com.studyhub.app.dto.auth.AuthUserVO;
import com.studyhub.app.dto.auth.ChangePasswordRequest;
import com.studyhub.app.dto.auth.LoginLogVO;
import com.studyhub.app.dto.auth.LoginRequest;
import com.studyhub.app.dto.auth.RefreshTokenRequest;
import com.studyhub.app.dto.auth.RegisterRequest;
import com.studyhub.app.dto.auth.TokenResponse;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;

/**
 * 认证与双 Token 会话服务接口。
 */
public interface AuthService {

    TokenResponse login(LoginRequest request, String clientIp, String userAgent);

    TokenResponse register(RegisterRequest request, String clientIp, String userAgent);

    TokenResponse refresh(RefreshTokenRequest request, String clientIp, String userAgent);

    void logout(AuthenticatedUser principal, String refreshToken);

    AuthUserVO getCurrentUser(Long userId);

    void changePassword(AuthenticatedUser principal, ChangePasswordRequest request);

    PageResult<LoginLogVO> listMyLoginLogs(Long userId, PageQuery pageQuery);
}
