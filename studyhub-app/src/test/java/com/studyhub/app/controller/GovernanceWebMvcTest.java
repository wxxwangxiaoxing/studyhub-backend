package com.studyhub.app.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.governance.AnnouncementVO;
import com.studyhub.app.dto.governance.ReportVO;
import com.studyhub.app.dto.governance.SubmitReportRequest;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.service.GovernanceService;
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
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ReportController.class, AdminGovernanceController.class})
@ContextConfiguration(classes = GovernanceWebMvcTest.TestApp.class)
@Import({
        ReportController.class,
        AdminGovernanceController.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        GovernanceWebMvcTest.JwtTestConfig.class
})
class GovernanceWebMvcTest {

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
    private GovernanceService governanceService;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @Test
    void activeAnnouncementsArePublicAndSubmitReportRequiresAuth() throws Exception {
        when(governanceService.listActiveAnnouncements()).thenReturn(List.of(
                AnnouncementVO.builder().id(1L).badge("v2.0").content("上线公告").build()
        ));

        mockMvc.perform(get("/api/v1/announcements/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(1));

        SubmitReportRequest req = new SubmitReportRequest();
        req.setTargetType("DOCUMENT");
        req.setTargetId("doc-1");
        req.setReason("垃圾广告");

        mockMvc.perform(post("/api/v1/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        String memberToken = jwtTokenProvider.generateAccessToken(102L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        when(governanceService.submitReport(any(), any()))
                .thenReturn(ReportVO.builder().id("rpt-1").status("PENDING").build());

        mockMvc.perform(post("/api/v1/reports")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("rpt-1"));
    }

    @Test
    void adminGovernanceEndpointsRequireAdminRole() throws Exception {
        String memberToken = jwtTokenProvider.generateAccessToken(102L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        mockMvc.perform(get("/api/v1/admin/reports")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        String adminToken = jwtTokenProvider.generateAccessToken(1L, "admin", List.of(RolePolicy.ADMIN), List.of()).token();
        when(governanceService.listReports(any()))
                .thenReturn(PageResult.of(List.of(ReportVO.builder().id("rpt-1").status("PENDING").build()), 1L, 1, 10));

        mockMvc.perform(get("/api/v1/admin/reports")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value("rpt-1"));
    }
}
