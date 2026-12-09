package com.studyhub.app.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.admin.AdminUserVO;
import com.studyhub.app.dto.admin.DashboardVO;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.service.AdminService;
import com.studyhub.common.api.PageResult;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminManagementController.class)
@ContextConfiguration(classes = AdminManagementWebMvcTest.TestApp.class)
@Import({AdminManagementController.class, SecurityConfig.class, JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class, GlobalExceptionHandler.class,
        AdminManagementWebMvcTest.JwtTestConfig.class})
class AdminManagementWebMvcTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    static class TestApp { }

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

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private AdminService adminService;
    @MockitoBean private TokenBlacklistService tokenBlacklistService;

    @Test
    void adminEndpointsRequireAdminRole() throws Exception {
        String memberToken = jwtTokenProvider.generateAccessToken(2L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        mockMvc.perform(get("/api/v1/admin/dashboard").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void dashboardAndUserStatusAreAvailableToAdmin() throws Exception {
        String adminToken = jwtTokenProvider.generateAccessToken(1L, "admin", List.of(RolePolicy.ADMIN), List.of()).token();
        when(adminService.dashboard()).thenReturn(DashboardVO.builder().totalUsers(3).pendingReports(1).build());
        when(adminService.updateUserStatus(any(), eq(2L), any(), any())).thenReturn(
                AdminUserVO.builder().id(2L).status("MUTED").role(RolePolicy.MEMBER).roleCodes(List.of(RolePolicy.MEMBER)).build());

        mockMvc.perform(get("/api/v1/admin/dashboard").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalUsers").value(3));

        mockMvc.perform(patch("/api/v1/admin/users/2/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("status", "MUTED", "reason", "广告"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(2))
                .andExpect(jsonPath("$.data.status").value("MUTED"));
    }
}
