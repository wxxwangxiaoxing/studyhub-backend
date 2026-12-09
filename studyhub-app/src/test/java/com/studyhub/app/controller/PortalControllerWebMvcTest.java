package com.studyhub.app.controller;

import com.studyhub.app.dto.portal.HotNewsItemVO;
import com.studyhub.app.dto.portal.PortalToolsResponse;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.service.PortalService;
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
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {PortalController.class, AdminPortalController.class})
@ContextConfiguration(classes = PortalControllerWebMvcTest.TestApp.class)
@Import({
        PortalController.class,
        AdminPortalController.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        PortalControllerWebMvcTest.JwtTestConfig.class
})
class PortalControllerWebMvcTest {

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
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private PortalService portalService;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @Test
    void publicPortalToolsAndHotNewsAreAccessibleWithoutAuth() throws Exception {
        when(portalService.listTools(eq("ALL"), eq(null), any()))
                .thenReturn(PortalToolsResponse.builder().pinnedToolIds(List.of()).items(List.of()).build());
        when(portalService.listHotNews(eq("ALL"), any()))
                .thenReturn(List.of(HotNewsItemVO.builder().id("news-1").title("MCP").build()));

        mockMvc.perform(get("/api/v1/portal/tools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"));

        mockMvc.perform(get("/api/v1/portal/hot-news"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("news-1"));
    }

    @Test
    void pinToolRequiresAuthAndAdminSourcesRequiresAdmin() throws Exception {
        mockMvc.perform(put("/api/v1/portal/tools/chatgpt/pin"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        String memberToken = jwtTokenProvider.generateAccessToken(102L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        mockMvc.perform(get("/api/v1/admin/portal/hot-news/sources")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
}
