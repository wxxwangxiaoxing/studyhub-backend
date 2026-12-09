package com.studyhub.app.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.auth.AssignRoleRequest;
import com.studyhub.app.dto.auth.AuthUserVO;
import com.studyhub.app.dto.auth.LoginRequest;
import com.studyhub.app.dto.auth.RoleVO;
import com.studyhub.app.dto.auth.TokenResponse;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.service.AuthService;
import com.studyhub.app.service.RbacService;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.domain.port.TokenBlacklistService;
import com.studyhub.infra.security.JwtAuthenticationFilter;
import com.studyhub.infra.security.JwtProperties;
import com.studyhub.infra.security.JwtTokenProvider;
import com.studyhub.infra.security.RestAccessDeniedHandler;
import com.studyhub.infra.security.RestAuthenticationEntryPoint;
import com.studyhub.infra.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AuthController.class, AdminRbacController.class})
@ContextConfiguration(classes = AuthAndRbacWebMvcTest.TestApp.class)
@Import({
        AuthController.class,
        AdminRbacController.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        AuthAndRbacWebMvcTest.JwtTestConfig.class
})
class AuthAndRbacWebMvcTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class})
    static class TestApp {
    }

    @TestConfiguration
    static class JwtTestConfig {
        @Bean
        JwtProperties jwtProperties() {
            JwtProperties props = new JwtProperties();
            props.setSecret("test-jwt-secret-at-least-32-bytes-long-123456");
            props.setAccessExpirationSeconds(900);
            props.setRefreshExpirationSeconds(604800);
            return props;
        }

        @Bean
        JwtTokenProvider jwtTokenProvider(JwtProperties props) {
            return new JwtTokenProvider(props);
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
    private RbacService rbacService;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @Test
    void loginEndpointIsPublicAndValidatesInput() throws Exception {
        TokenResponse resp = TokenResponse.builder()
                .accessToken("acc")
                .refreshToken("ref")
                .tokenType("Bearer")
                .expiresIn(900)
                .user(AuthUserVO.builder().id(1L).username("alice").role(RolePolicy.MEMBER).build())
                .build();
        when(authService.login(any(), any(), any())).thenReturn(resp);

        LoginRequest req = new LoginRequest();
        req.setAccount("alice");
        req.setPassword("secret123");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.accessToken").value("acc"));

        LoginRequest badReq = new LoginRequest();
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void meRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        String token = jwtTokenProvider.generateAccessToken(1L, "alice", List.of(RolePolicy.MEMBER), List.of("doc:read")).token();
        when(authService.getCurrentUser(1L)).thenReturn(AuthUserVO.builder().id(1L).username("alice").role(RolePolicy.MEMBER).build());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.username").value("alice"));
    }

    @Test
    void adminRbacRequiresAdminRole() throws Exception {
        String memberToken = jwtTokenProvider.generateAccessToken(2L, "bob", List.of(RolePolicy.MEMBER), List.of("doc:read")).token();
        mockMvc.perform(get("/api/v1/admin/rbac/roles")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        String adminToken = jwtTokenProvider.generateAccessToken(1L, "admin", List.of(RolePolicy.ADMIN), List.of("admin:rbac")).token();
        when(rbacService.listRoles()).thenReturn(List.of(RoleVO.builder().id(1L).roleCode(RolePolicy.ADMIN).roleName("管理员").build()));

        mockMvc.perform(get("/api/v1/admin/rbac/roles")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data[0].roleCode").value(RolePolicy.ADMIN));

        AssignRoleRequest assignReq = new AssignRoleRequest();
        assignReq.setRoleCodes(List.of(RolePolicy.AUTHOR));
        when(rbacService.assignUserRoles(any(), eq(2L), any(), any())).thenReturn(List.of(RolePolicy.AUTHOR));

        mockMvc.perform(put("/api/v1/admin/rbac/users/2/roles")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(assignReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data[0]").value(RolePolicy.AUTHOR));
    }
}
