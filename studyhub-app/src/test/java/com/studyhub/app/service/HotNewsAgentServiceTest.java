package com.studyhub.app.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.admin.AgentPolicyVO;
import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.admin.SaveAgentPolicyRequest;
import com.studyhub.app.service.impl.HotNewsAgentServiceImpl;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.AdminConstants;
import com.studyhub.domain.model.AsyncTask;
import com.studyhub.domain.model.HotNewsAgentLog;
import com.studyhub.domain.model.HotNewsAgentPolicy;
import com.studyhub.domain.model.HotNewsItem;
import com.studyhub.domain.model.HotNewsSource;
import com.studyhub.domain.port.AiChatRepository;
import com.studyhub.domain.port.AiGatewayClient;
import com.studyhub.domain.port.AiGatewayClient.HotNewsCandidate;
import com.studyhub.domain.port.AiGatewayClient.HotNewsCollectionResult;
import com.studyhub.domain.port.AiGatewayClient.AiUsage;
import com.studyhub.domain.port.PortalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotNewsAgentServiceTest {

    @Mock private AiChatRepository aiChatRepository;
    @Mock private PortalRepository portalRepository;
    @Mock private AuditLogRecorder auditLogRecorder;
    @Mock private AsyncTaskService asyncTaskService;
    @Mock private AiGatewayClient aiGatewayClient;
    private HotNewsAgentService service;
    private final TestAuthenticatedUser admin = new TestAuthenticatedUser(1L, "admin", "jti",
            Instant.now().plusSeconds(60), List.of(RolePolicy.ADMIN), List.of());

    @BeforeEach
    void setUp() {
        service = new HotNewsAgentServiceImpl(aiChatRepository, portalRepository, auditLogRecorder,
                asyncTaskService, aiGatewayClient, new ObjectMapper());
    }

    @Test
    void manualRunCollectsAllEnabledSourcesFiltersThenUpsertsAndCompletesLog() {
        when(aiChatRepository.findAgentPolicy()).thenReturn(policy("spam, 广告"));
        when(portalRepository.listHotNewsSources()).thenReturn(List.of(
                source("GITHUB", true), source("HN", false)));
        AiUsage usage = new AiUsage("test-model", 120, 30, 150, "PROVIDER", 850);
        when(aiGatewayClient.collectHotNews(anyList(), anyList(), eq(25))).thenReturn(new HotNewsCollectionResult(
                List.of(candidate("GITHUB", "good news"), candidate("GITHUB", "spam news")), Map.of(), usage));
        when(portalRepository.listHotNewsForAgent(100)).thenReturn(List.of(
                HotNewsItem.builder().id("old-spam").title("old spam").aiSummary("").isBlocked(false).build()));
        when(portalRepository.blockHotNewsIfCurrent("old-spam", false)).thenReturn(1);
        when(portalRepository.upsertHotNews(any())).thenReturn(1);
        when(portalRepository.updateHotNewsSourceStatus(anyString(), any(), anyInt(), any())).thenReturn(1);
        AsyncTask task = task("{\"clientIp\":\"127.0.0.1\",\"triggeredBy\":1,\"sourceKeys\":[]}");
        when(asyncTaskService.create(eq("HOT_NEWS_AGENT"), eq(1L), any(), anyString(), eq(3))).thenReturn(task);

        AsyncTaskAcceptedVO accepted = service.startRun(admin, "127.0.0.1", null);

        verify(aiChatRepository).insertAgentLog(any(HotNewsAgentLog.class));
        service.executeTask(task);
        ArgumentCaptor<HotNewsItem> saved = ArgumentCaptor.forClass(HotNewsItem.class);
        verify(portalRepository).upsertHotNews(saved.capture());
        assertEquals("good news", saved.getValue().getTitle());
        assertEquals("job-1", saved.getValue().getBatchId());
        assertEquals("https://example.com/good-news", saved.getValue().getUrlHash());
        verify(portalRepository).blockHotNewsIfCurrent("old-spam", false);
        verify(aiChatRepository).completeAgentLog(eq(accepted.getJobId()), eq(0), anyInt(), eq(2), eq(1), eq(usage), any());
        verify(asyncTaskService).succeed(eq(task), any());
        verify(auditLogRecorder, times(2)).record(eq(1L), eq(AdminConstants.ACTION_AGENT_RUN), any(), any(), any(), any(), any());
    }

    @Test
    void partialSourceFailureIsIsolatedAndMarksOnlyFailedSource() {
        when(aiChatRepository.findAgentPolicy()).thenReturn(policy("spam"));
        when(portalRepository.listHotNewsSources()).thenReturn(List.of(source("GITHUB", true), source("HN", true)));
        when(aiGatewayClient.collectHotNews(anyList(), anyList(), eq(25))).thenReturn(new HotNewsCollectionResult(
                List.of(candidate("GITHUB", "good news")), Map.of("HN", "数据源请求超时")));
        when(portalRepository.listHotNewsForAgent(100)).thenReturn(List.of());
        when(portalRepository.upsertHotNews(any())).thenReturn(1);
        when(portalRepository.updateHotNewsSourceStatus(anyString(), any(), anyInt(), any())).thenReturn(1);

        service.executeTask(task("{\"triggeredBy\":1,\"sourceKeys\":[]}"));

        verify(portalRepository).updateHotNewsSourceStatus(eq("GITHUB"), any(), eq(0), eq(null));
        verify(portalRepository).updateHotNewsSourceStatus(eq("HN"), any(), eq(2), eq("数据源请求超时"));
        verify(aiChatRepository).completeAgentLog(eq("job-1"), eq(1), anyInt(), eq(1), eq(1), eq(null), any());
        verify(asyncTaskService).succeed(any(), any());
    }

    @Test
    void sourceUpsertFailureDoesNotStopOtherSources() {
        when(aiChatRepository.findAgentPolicy()).thenReturn(policy(""));
        when(portalRepository.listHotNewsSources()).thenReturn(List.of(source("GITHUB", true), source("HN", true)));
        when(aiGatewayClient.collectHotNews(anyList(), anyList(), eq(25))).thenReturn(new HotNewsCollectionResult(
                List.of(candidate("GITHUB", "github news"), candidate("HN", "hn news")), Map.of()));
        when(portalRepository.listHotNewsForAgent(100)).thenReturn(List.of());
        when(portalRepository.upsertHotNews(any())).thenAnswer(invocation -> {
            HotNewsItem item = invocation.getArgument(0);
            if ("GITHUB".equals(item.getSourceKey())) throw new IllegalStateException("db failure");
            return 1;
        });
        when(portalRepository.updateHotNewsSourceStatus(anyString(), any(), anyInt(), any())).thenReturn(1);

        service.executeTask(task("{\"triggeredBy\":1,\"sourceKeys\":[]}"));

        verify(portalRepository).updateHotNewsSourceStatus(eq("GITHUB"), any(), eq(2), eq("部分热榜条目落库失败"));
        verify(portalRepository).updateHotNewsSourceStatus(eq("HN"), any(), eq(0), eq(null));
        verify(aiChatRepository).completeAgentLog(eq("job-1"), eq(1), anyInt(), eq(2), eq(1), eq(null), any());
        verify(asyncTaskService).succeed(any(), any());
    }

    @Test
    void automaticRunUsesRequestedSourceKeysAndSystemOperator() {
        when(aiChatRepository.findAgentPolicy()).thenReturn(policy(""));
        when(portalRepository.listHotNewsSources()).thenReturn(List.of(source("GITHUB", true), source("HN", true)));
        when(aiGatewayClient.collectHotNews(anyList(), anyList(), eq(25))).thenReturn(
                new HotNewsCollectionResult(List.of(), Map.of()));
        when(portalRepository.listHotNewsForAgent(100)).thenReturn(List.of());
        when(portalRepository.updateHotNewsSourceStatus(anyString(), any(), anyInt(), any())).thenReturn(1);
        AsyncTask pending = task("{\"clientIp\":\"\",\"triggeredBy\":0,\"sourceKeys\":[\"HN\"]}");
        AsyncTask running = task("{}");
        running.setStatus("RUNNING");
        when(asyncTaskService.create(eq("HOT_NEWS_AGENT"), eq(0L), eq("hot-news:auto:HN:never"),
                anyString(), eq(3))).thenReturn(pending, running);

        service.startAutomaticRun(List.of("HN"), "hot-news:auto:HN:never");
        service.startAutomaticRun(List.of("HN"), "hot-news:auto:HN:never");

        verify(aiChatRepository, times(1)).insertAgentLog(any(HotNewsAgentLog.class));
        service.executeTask(pending);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Map<String, Object>>> request = ArgumentCaptor.forClass(List.class);
        verify(aiGatewayClient).collectHotNews(request.capture(), anyList(), eq(25));
        assertEquals(1, request.getValue().size());
        assertEquals("HN", request.getValue().get(0).get("sourceKey"));
        verify(portalRepository, never()).updateHotNewsSourceStatus(eq("GITHUB"), any(), anyInt(), any());
    }

    @Test
    void allSourceFailuresProduceFailedTaskTerminalState() {
        when(aiChatRepository.findAgentPolicy()).thenReturn(policy(""));
        when(portalRepository.listHotNewsSources()).thenReturn(List.of(source("GITHUB", true), source("HN", true)));
        when(aiGatewayClient.collectHotNews(anyList(), anyList(), eq(25))).thenReturn(new HotNewsCollectionResult(
                List.of(), Map.of("GITHUB", "timeout", "HN", "HTTP 503")));
        when(portalRepository.listHotNewsForAgent(100)).thenReturn(List.of());
        when(portalRepository.updateHotNewsSourceStatus(anyString(), any(), anyInt(), any())).thenReturn(1);

        service.executeTask(task("{\"triggeredBy\":0,\"sourceKeys\":[\"GITHUB\",\"HN\"]}"));

        verify(aiChatRepository).completeAgentLog(eq("job-1"), eq(2), anyInt(), eq(0), eq(0), eq(null), any());
        verify(asyncTaskService).fail(any(), eq("HOT_NEWS_AGENT_FAILED"), anyString());
        verify(asyncTaskService, never()).succeed(any(), any());
    }

    @Test
    void gatewayFailureMarksEverySelectedSourceAndFailsTask() {
        when(aiChatRepository.findAgentPolicy()).thenReturn(policy(""));
        when(portalRepository.listHotNewsSources()).thenReturn(List.of(source("GITHUB", true), source("HN", true)));
        when(aiGatewayClient.collectHotNews(anyList(), anyList(), eq(25)))
                .thenThrow(new IllegalStateException("AI 服务不可用"));
        when(portalRepository.updateHotNewsSourceStatus(anyString(), any(), anyInt(), any())).thenReturn(1);

        service.executeTask(task("{\"triggeredBy\":1,\"sourceKeys\":[]}"));

        verify(portalRepository).updateHotNewsSourceStatus(eq("GITHUB"), any(), eq(2), anyString());
        verify(portalRepository).updateHotNewsSourceStatus(eq("HN"), any(), eq(2), anyString());
        verify(aiChatRepository).completeAgentLog(eq("job-1"), eq(2), anyInt(), eq(0), eq(0), eq(null), any());
        verify(asyncTaskService).fail(any(), eq("HOT_NEWS_AGENT_FAILED"), anyString());
    }

    @Test
    void idempotentManualRunDoesNotInsertDuplicateLog() {
        AsyncTask task = task("{}");
        task.setStatus("RUNNING");
        when(asyncTaskService.create(eq("HOT_NEWS_AGENT"), eq(1L), eq("same-key"), anyString(), eq(3)))
                .thenReturn(task);

        service.startRun(admin, "127.0.0.1", "same-key");
        service.startRun(admin, "127.0.0.1", "same-key");

        verify(aiChatRepository, times(0)).insertAgentLog(any(HotNewsAgentLog.class));
        verify(auditLogRecorder, times(0)).record(eq(1L), eq(AdminConstants.ACTION_AGENT_RUN), any(), any(), any(), any(), any());
    }

    @Test
    void updatesPolicyAndAudits() {
        when(aiChatRepository.findAgentPolicyForUpdate()).thenReturn(HotNewsAgentPolicy.builder().id(1L)
                .modelName("old").maxBatchItems(10).autoTranslateZh(false).autoCirclePrompt(false).blockedKeywords("").build());
        when(aiChatRepository.updateAgentPolicy(any())).thenReturn(1);
        SaveAgentPolicyRequest request = new SaveAgentPolicyRequest();
        request.setModelName("new-model");
        request.setMaxBatchItems(50);
        request.setAutoTranslateZh(true);
        request.setAutoCirclePrompt(true);
        request.setBlockedKeywords("spam");

        AgentPolicyVO result = service.updatePolicy(admin, request, "127.0.0.1");

        assertEquals("new-model", result.getModelName());
        verify(auditLogRecorder).record(eq(1L), eq(AdminConstants.ACTION_AGENT_POLICY), any(), any(), any(), any(), eq("127.0.0.1"));
    }

    private HotNewsAgentPolicy policy(String blockedKeywords) {
        return HotNewsAgentPolicy.builder().id(1L).modelName("model")
                .maxBatchItems(25).autoTranslateZh(true).autoCirclePrompt(true)
                .blockedKeywords(blockedKeywords).build();
    }

    private HotNewsSource source(String key, boolean enabled) {
        return HotNewsSource.builder().id("src-" + key).name(key + " source").sourceKey(key)
                .sourceType("HTML").sourceUrl("https://example.com/feed").maxItems(20)
                .enabled(enabled).intervalMinutes(15).build();
    }

    private HotNewsCandidate candidate(String key, String title) {
        return new HotNewsCandidate(key, key + " source", title, "summary", "技术", "10 points",
                "https://example.com/" + title.replace(" ", "-"), "2026-11-30T10:00:00Z");
    }

    private AsyncTask task(String payload) {
        return AsyncTask.builder().id("job-1").type("HOT_NEWS_AGENT").status("PENDING")
                .createdBy(1L).payloadJson(payload).build();
    }
}
