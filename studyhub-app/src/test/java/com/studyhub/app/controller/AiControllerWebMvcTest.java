package com.studyhub.app.controller;

import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.admin.AsyncTaskVO;
import com.studyhub.app.dto.ai.AiChatSessionVO;
import com.studyhub.app.dto.ai.AiSummaryJobVO;
import com.studyhub.app.dto.ai.AiSummaryVO;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.filter.RequestIdFilter;
import com.studyhub.app.service.AsyncTaskService;
import com.studyhub.app.service.AiService;
import com.studyhub.app.service.AiSummaryService;
import com.studyhub.app.service.HotNewsAgentService;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AiController.class, AdminAiAgentController.class})
@ContextConfiguration(classes = AiControllerWebMvcTest.TestApp.class)
@Import({
        AiController.class,
        AdminAiAgentController.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        RequestIdFilter.class,
        AiControllerWebMvcTest.ActuatorTestController.class,
        AiControllerWebMvcTest.JwtTestConfig.class
})
class AiControllerWebMvcTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class})
    static class TestApp {
    }

    @RestController
    static class ActuatorTestController {
        @GetMapping("/actuator/health")
        Map<String, String> health() {
            return Map.of("status", "UP");
        }

        @GetMapping("/actuator/metrics")
        Map<String, String> metrics() {
            return Map.of("status", "OK");
        }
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
    private AiService aiService;

    @MockitoBean
    private AiSummaryService aiSummaryService;

    @MockitoBean
    private AsyncTaskService asyncTaskService;

    @MockitoBean
    private HotNewsAgentService hotNewsAgentService;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @Test
    void aiSessionsRequireAuthAndOrganizeRequiresAuthorOrAdmin() throws Exception {
        mockMvc.perform(get("/api/v1/ai/sessions")
                        .header("X-Request-Id", "req-unauthorized"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Request-Id", "req-unauthorized"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        String memberToken = jwtTokenProvider.generateAccessToken(102L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        when(aiService.listSessions(102L)).thenReturn(List.of(AiChatSessionVO.builder().id("ais-1").title("新对话").build()));

        mockMvc.perform(get("/api/v1/ai/sessions")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("ais-1"));

        MockMultipartFile file = new MockMultipartFile("file", "notes.md", "text/markdown", "# Hi".getBytes());
        mockMvc.perform(multipart("/api/v1/ai/organize-document")
                        .file(file)
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void actuatorHealthIsPublicButMetricsRequireAdmin() throws Exception {
        mockMvc.perform(get("/actuator/health")
                        .header("X-Request-Id", "req-health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "req-health"));

        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());

        String adminToken = jwtTokenProvider.generateAccessToken(1L, "admin", List.of(RolePolicy.ADMIN), List.of()).token();
        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void adminAiEndpointsRequireAdminRole() throws Exception {
        String memberToken = jwtTokenProvider.generateAccessToken(102L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        mockMvc.perform(get("/api/v1/admin/ai/agent-logs")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void adminAgentRunAndReindexReturnAcceptedWithStatusUrl() throws Exception {
        String adminToken = jwtTokenProvider.generateAccessToken(1L, "admin", List.of(RolePolicy.ADMIN), List.of()).token();
        when(hotNewsAgentService.startRun(any(), any(), any())).thenReturn(AsyncTaskAcceptedVO.of("job-agent"));
        when(aiService.reindexDocument(any(), eq("doc-1"), any(), eq("reindex-1")))
                .thenReturn(AsyncTaskAcceptedVO.of("job-reindex"));
        when(aiService.rebuildAllRagIndexes(any(), any(), eq("rebuild-1")))
                .thenReturn(AsyncTaskAcceptedVO.of("job-rebuild"));

        mockMvc.perform(post("/api/v1/admin/ai/agent-runs")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "agent-1"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.jobId").value("job-agent"))
                .andExpect(jsonPath("$.data.statusUrl").value("/api/v1/admin/ai/tasks/job-agent"));

        mockMvc.perform(post("/api/v1/admin/ai/documents/doc-1/reindex")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "reindex-1"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.jobId").value("job-reindex"))
                .andExpect(jsonPath("$.data.statusUrl").value("/api/v1/admin/ai/tasks/job-reindex"));

        mockMvc.perform(post("/api/v1/admin/ai/rag/rebuild")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "rebuild-1"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.jobId").value("job-rebuild"));
    }

    @Test
    void circleSummaryEndpointsReturnAcceptedTaskAndSummary() throws Exception {
        String memberToken = jwtTokenProvider.generateAccessToken(102L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        when(aiSummaryService.createSummary(any(), eq("CIRCLE"), eq("cir-1"), eq("summary-1")))
                .thenReturn(AsyncTaskAcceptedVO.of("job-summary", "/api/v1/ai/summaries/job-summary"));
        when(aiSummaryService.getSummaryJob(any(), eq("job-summary")))
                .thenReturn(AiSummaryJobVO.builder().jobId("job-summary").type("AI_SUMMARY").status("SUCCEEDED")
                        .summaryMd("总结").build());
        when(aiSummaryService.getLatestCircleSummary(any(), eq("cir-1")))
                .thenReturn(AiSummaryVO.builder().targetId("cir-1").summaryMd("最新总结").status("SUCCEEDED").build());

        mockMvc.perform(post("/api/v1/ai/summaries")
                        .header("Authorization", "Bearer " + memberToken)
                        .header("Idempotency-Key", "summary-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"CIRCLE\",\"targetId\":\"cir-1\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.jobId").value("job-summary"))
                .andExpect(jsonPath("$.data.statusUrl").value("/api/v1/ai/summaries/job-summary"));

        mockMvc.perform(get("/api/v1/ai/summaries/job-summary")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summaryMd").value("总结"));

        mockMvc.perform(get("/api/v1/ai/circles/cir-1/summary")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summaryMd").value("最新总结"));
    }

    @Test
    void adminTaskStatusReturnsProgressErrorAndResult() throws Exception {
        String adminToken = jwtTokenProvider.generateAccessToken(1L, "admin", List.of(RolePolicy.ADMIN), List.of()).token();
        when(asyncTaskService.getTask("job-1")).thenReturn(new AsyncTaskVO(
                "job-1", "RAG_REINDEX", "SUCCEEDED", 100, 1, 3,
                null, null, null, null, null, null, 1L, null, null));

        mockMvc.perform(get("/api/v1/admin/ai/tasks/job-1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobId").value("job-1"))
                .andExpect(jsonPath("$.data.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data.progress").value(100));
    }
}
