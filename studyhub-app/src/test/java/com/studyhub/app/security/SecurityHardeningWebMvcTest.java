package com.studyhub.app.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.controller.AiController;
import com.studyhub.app.controller.AuthController;
import com.studyhub.app.controller.DocumentController;
import com.studyhub.app.dto.auth.ChangePasswordRequest;
import com.studyhub.app.dto.auth.LoginRequest;
import com.studyhub.app.dto.auth.RefreshTokenRequest;
import com.studyhub.app.dto.auth.RegisterRequest;
import com.studyhub.app.dto.auth.TokenResponse;
import com.studyhub.app.dto.doc.DocumentListItemVO;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.service.AiService;
import com.studyhub.app.service.AiSummaryService;
import com.studyhub.app.service.AuthService;
import com.studyhub.app.service.DocumentService;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.port.TokenBlacklistService;
import com.studyhub.infra.security.JwtAuthenticationFilter;
import com.studyhub.infra.security.JwtProperties;
import com.studyhub.infra.security.JwtTokenProvider;
import com.studyhub.infra.security.RateLimitService;
import com.studyhub.infra.security.RestAccessDeniedHandler;
import com.studyhub.infra.security.RestAuthenticationEntryPoint;
import com.studyhub.infra.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AuthController.class, AiController.class, DocumentController.class})
@ContextConfiguration(classes = SecurityHardeningWebMvcTest.TestApp.class)
@Import({
        AuthController.class,
        AiController.class,
        DocumentController.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        SecurityHardeningWebMvcTest.JwtTestConfig.class
})
class SecurityHardeningWebMvcTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    static class TestApp {
    }

    @TestConfiguration
    static class JwtTestConfig {
        @Bean
        JwtProperties jwtProperties() {
            JwtProperties properties = new JwtProperties();
            properties.setSecret("test-jwt-secret-at-least-32-bytes-long-123456");
            properties.setAccessExpirationSeconds(900);
            properties.setRefreshExpirationSeconds(604800);
            return properties;
        }

        @Bean
        JwtTokenProvider jwtTokenProvider(JwtProperties properties) {
            return new JwtTokenProvider(properties);
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private AuthService authService;
    @MockitoBean
    private AiService aiService;
    @MockitoBean
    private AiSummaryService aiSummaryService;
    @MockitoBean
    private DocumentService documentService;
    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;
    @MockitoBean
    private RateLimitService rateLimitService;

    @Test
    void loginRateLimitReturns429AndRefreshTokenStaysOutOfJson() throws Exception {
        when(rateLimitService.tryConsume(anyString(), eq(10), eq(Duration.ofSeconds(60))))
                .thenReturn(new RateLimitService.RateLimitDecision(true, 0),
                        new RateLimitService.RateLimitDecision(false, 30));
        when(authService.login(any(), anyString(), anyString())).thenReturn(TokenResponse.builder()
                .accessToken("access")
                .refreshToken("refresh")
                .tokenType("Bearer")
                .expiresIn(900)
                .build());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Secure")));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest())))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "30"))
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));

        ArgumentCaptor<LoginRequest> requestCaptor = ArgumentCaptor.forClass(LoginRequest.class);
        verify(authService, times(1)).login(requestCaptor.capture(), anyString(), anyString());
        org.junit.jupiter.api.Assertions.assertEquals("alice", requestCaptor.getValue().getAccount());
    }

    @Test
    void authRateLimitAndAuditShareTheServletConnectionAddress() throws Exception {
        when(rateLimitService.tryConsume(anyString(), eq(10), eq(Duration.ofSeconds(60))))
                .thenReturn(new RateLimitService.RateLimitDecision(true, 0));
        when(authService.login(any(), anyString(), anyString())).thenReturn(TokenResponse.builder()
                .accessToken("access")
                .refreshToken("refresh")
                .expiresIn(900)
                .build());
        LoginRequest bobRequest = loginRequest();
        bobRequest.setAccount("bob");

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(request -> { request.setRemoteAddr("192.0.2.10"); return request; })
                        .header("X-Forwarded-For", "198.51.100.3")
                        .header("X-Real-IP", "203.0.113.4")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest())))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(request -> { request.setRemoteAddr("192.0.2.10"); return request; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bobRequest)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(request -> { request.setRemoteAddr("192.0.2.11"); return request; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest())))
                .andExpect(status().isOk());

        ArgumentCaptor<String> bucketCaptor = ArgumentCaptor.forClass(String.class);
        verify(rateLimitService, times(3)).tryConsume(bucketCaptor.capture(), eq(10), eq(Duration.ofSeconds(60)));
        List<String> buckets = bucketCaptor.getAllValues();
        assertEquals(JwtTokenProvider.sha256Hex("login\n192.0.2.10\nalice"), buckets.get(0));
        assertNotEquals(buckets.get(0), buckets.get(1));
        assertNotEquals(buckets.get(0), buckets.get(2));
        verify(authService, times(2)).login(any(), eq("192.0.2.10"), anyString());
        verify(authService).login(any(), eq("192.0.2.11"), anyString());
    }

    @Test
    void registerAndRefreshAreLimitedBeforeControllerExecution() throws Exception {
        when(rateLimitService.tryConsume(anyString(), eq(5), eq(Duration.ofSeconds(60))))
                .thenReturn(new RateLimitService.RateLimitDecision(false, 45));
        RegisterRequest registerRequest = new RegisterRequest();
        registerRequest.setUsername("alice");
        registerRequest.setDisplayName("Alice");
        registerRequest.setEmail("alice@example.com");
        registerRequest.setPassword("secret123");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerRequest)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "45"));
        verify(authService, never()).register(any(), anyString(), anyString());

        when(rateLimitService.tryConsume(anyString(), eq(30), eq(Duration.ofSeconds(60))))
                .thenReturn(new RateLimitService.RateLimitDecision(false, 20));
        RefreshTokenRequest refreshRequest = new RefreshTokenRequest();
        refreshRequest.setRefreshToken("invalid-refresh-token");

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(refreshRequest)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "20"));
        verify(authService, never()).refresh(any(), anyString(), anyString());
    }

    @Test
    void aiRateLimitUsesAuthenticatedUserBucket() throws Exception {
        when(rateLimitService.tryConsume(anyString(), eq(20), eq(Duration.ofSeconds(60))))
                .thenReturn(new RateLimitService.RateLimitDecision(false, 15),
                        new RateLimitService.RateLimitDecision(true, 0));
        when(aiService.listSessions(103L)).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/ai/sessions")
                        .header(HttpHeaders.AUTHORIZATION, bearer(102L, "user-102")))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "15"));

        mockMvc.perform(get("/api/v1/ai/sessions")
                        .header(HttpHeaders.AUTHORIZATION, bearer(103L, "user-103")))
                .andExpect(status().isOk());

        ArgumentCaptor<String> bucketCaptor = ArgumentCaptor.forClass(String.class);
        verify(rateLimitService, times(2)).tryConsume(bucketCaptor.capture(), eq(20), eq(Duration.ofSeconds(60)));
        assertNotEquals(bucketCaptor.getAllValues().get(0), bucketCaptor.getAllValues().get(1));
        verify(aiService, never()).listSessions(102L);
    }

    @Test
    void rateLimitRedisFailureReturns503() throws Exception {
        when(rateLimitService.tryConsume(anyString(), eq(10), eq(Duration.ofSeconds(60))))
                .thenThrow(new BizException(ErrorCode.SERVICE_UNAVAILABLE, "限流服务暂不可用"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest())))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
        verify(authService, never()).login(any(), anyString(), anyString());
    }

    @Test
    void blacklistReadFailureReturns503WhilePublicReadRemainsAvailable() throws Exception {
        when(tokenBlacklistService.isBlacklisted(anyString()))
                .thenThrow(new BizException(ErrorCode.SERVICE_UNAVAILABLE, "认证服务暂不可用"));
        when(documentService.listDocuments(any(), any())).thenReturn(
                PageResult.of(List.of(DocumentListItemVO.builder().id("doc-1").title("Test").build()), 1L, 1, 10));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(1L, "alice")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        mockMvc.perform(get("/api/v1/documents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"));
    }

    @Test
    void logoutAndPasswordBlacklistWriteFailuresReturn503() throws Exception {
        doThrow(new BizException(ErrorCode.SERVICE_UNAVAILABLE, "令牌撤销服务暂不可用"))
                .when(authService).logout(any(), any());
        doThrow(new BizException(ErrorCode.SERVICE_UNAVAILABLE, "令牌撤销服务暂不可用"))
                .when(authService).changePassword(any(), any());
        ChangePasswordRequest passwordRequest = new ChangePasswordRequest();
        passwordRequest.setCurrentPassword("oldPass123");
        passwordRequest.setNewPassword("newPass456");

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, bearer(1L, "alice")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        mockMvc.perform(put("/api/v1/auth/password")
                        .header(HttpHeaders.AUTHORIZATION, bearer(1L, "alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(passwordRequest)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
    }

    @Test
    void securityHeadersAreExplicitAndHstsIsOnlySentOverHttps() throws Exception {
        when(documentService.listDocuments(any(), any())).thenReturn(
                PageResult.of(List.of(), 0L, 1, 10));

        mockMvc.perform(get("/api/v1/documents"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("script-src 'self' 'unsafe-inline'")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=(), usb=()"))
                .andExpect(header().doesNotExist("Strict-Transport-Security"));

        mockMvc.perform(get("/api/v1/documents").secure(true))
                .andExpect(status().isOk())
                .andExpect(header().string("Strict-Transport-Security", containsString("max-age=31536000")));
    }

    @Test
    void corsExposesRequestIdAndRetryAfter() throws Exception {
        mockMvc.perform(options("/api/v1/ai/sessions")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, HttpHeaders.AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, containsString("X-Request-Id")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, containsString("Retry-After")));
    }

    @Test
    void swaggerAndAdminRemainClosedByDefault() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().is4xxClientError());
        mockMvc.perform(get("/v3/api-docs.yaml"))
                .andExpect(status().is4xxClientError());

        mockMvc.perform(get("/api/v1/admin/rbac/roles")
                        .header(HttpHeaders.AUTHORIZATION, bearer(2L, "member")))
                .andExpect(status().isForbidden());
    }

    private LoginRequest loginRequest() {
        LoginRequest request = new LoginRequest();
        request.setAccount("alice");
        request.setPassword("secret123");
        return request;
    }

    private String bearer(long userId, String username) {
        return "Bearer " + jwtTokenProvider.generateAccessToken(
                userId, username, List.of(RolePolicy.MEMBER), List.of()).token();
    }
}
