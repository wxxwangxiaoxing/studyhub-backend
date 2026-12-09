package com.studyhub.app.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.GrowthConstants;
import com.studyhub.app.dto.growth.CheckinVO;
import com.studyhub.app.dto.growth.GrantBadgeRequest;
import com.studyhub.app.dto.growth.PinnedBadgeVO;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.service.UserGrowthService;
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

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserGrowthController.class)
@ContextConfiguration(classes = UserGrowthWebMvcTest.TestApp.class)
@Import({
        UserGrowthController.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        UserGrowthWebMvcTest.JwtTestConfig.class
})
class UserGrowthWebMvcTest {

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
    private UserGrowthService userGrowthService;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @Test
    void checkinRequiresAuthAndReturnsStreak() throws Exception {
        mockMvc.perform(post("/api/v1/users/me/checkin"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        String memberToken = jwtTokenProvider.generateAccessToken(102L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        when(userGrowthService.checkin(102L))
                .thenReturn(CheckinVO.builder().checkedInToday(true).streakDays(4).alreadyCheckedIn(false).build());

        mockMvc.perform(post("/api/v1/users/me/checkin")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.streakDays").value(4));
    }

    @Test
    void guestsCanReadPublicPinnedBadgesButCannotReadPersonalProgress() throws Exception {
        when(userGrowthService.listPublicPinnedBadges(102L)).thenReturn(List.of(
                new PinnedBadgeVO(GrowthConstants.BADGE_FIRST_DOC, "初露锋芒", "首次发文", "BRONZE", "/badges/badge-doc.jpg", null)));

        mockMvc.perform(get("/api/v1/users/102/badges/pinned"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].code").value(GrowthConstants.BADGE_FIRST_DOC))
                .andExpect(jsonPath("$.data[0].currentValue").doesNotExist())
                .andExpect(jsonPath("$.data[0].targetValue").doesNotExist());

        mockMvc.perform(get("/api/v1/users/me/badges"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void grantBadgeRequiresAdminRole() throws Exception {
        String memberToken = jwtTokenProvider.generateAccessToken(102L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        GrantBadgeRequest req = new GrantBadgeRequest();
        req.setUserId(101L);
        req.setBadgeCode(GrowthConstants.BADGE_COMMUNITY_BUILDER);

        mockMvc.perform(post("/api/v1/admin/badges/grant")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
}
