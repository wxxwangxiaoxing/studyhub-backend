package com.studyhub.app.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.circle.CircleVO;
import com.studyhub.app.dto.circle.CreateCircleRequest;
import com.studyhub.app.dto.circle.TopicVO;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.service.CircleService;
import com.studyhub.app.service.TopicService;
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
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {CircleController.class, TopicController.class}, properties = "studyhub.swagger.enabled=true")
@ContextConfiguration(classes = CircleAndTopicWebMvcTest.TestApp.class)
@ImportAutoConfiguration({SpringDocConfiguration.class, SpringDocWebMvcConfiguration.class})
@Import({
        CircleController.class,
        TopicController.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        CircleAndTopicWebMvcTest.JwtTestConfig.class
})
class CircleAndTopicWebMvcTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class})
    @EnableConfigurationProperties(SpringDocConfigProperties.class)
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
    private CircleService circleService;

    @MockitoBean
    private TopicService topicService;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @Test
    void circleOpenApiDescribesQueryParametersAndProtectedOperations() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/circles'].get.summary").value("分页查询圈子"))
                .andExpect(jsonPath("$.paths['/api/v1/circles'].get.parameters[*].name", hasItem("joinedOnly")))
                .andExpect(jsonPath("$.paths['/api/v1/circles'].get.parameters[*].name", hasItem("page")))
                .andExpect(jsonPath("$.paths['/api/v1/circles'].get.parameters[?(@.name == 'principal')]").isEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/circles'].get.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/circles/{circleId}/policy'].patch.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
    }

    @Test
    void publicCircleAndTopicListsAreAccessibleWithoutAuth() throws Exception {
        when(circleService.listCircles(any(), any()))
                .thenReturn(PageResult.of(List.of(CircleVO.builder().id("cir-1").name("Java 架构").build()), 1L, 1, 10));
        when(topicService.listTopics(any()))
                .thenReturn(PageResult.of(List.of(TopicVO.builder().id("top-1").title("话题1").build()), 1L, 1, 10));

        mockMvc.perform(get("/api/v1/circles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value("cir-1"));

        mockMvc.perform(get("/api/v1/topics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value("top-1"));
    }

    @Test
    void joinRequestsListRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/circles/cir-1/join-requests"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void createCircleRequiresAuthAndValidatesBody() throws Exception {
        String token = jwtTokenProvider.generateAccessToken(102L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        CreateCircleRequest req = new CreateCircleRequest();
        req.setName("Rust 研习社");
        req.setCategory("后端架构");
        req.setJoinPolicy("PUBLIC");

        when(circleService.createCircle(any(), any()))
                .thenReturn(CircleVO.builder().id("cir-new").name("Rust 研习社").build());

        mockMvc.perform(post("/api/v1/circles")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("cir-new"));
    }
}
