package com.studyhub.app.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.ai.AiSummaryJobVO;
import com.studyhub.app.dto.ai.AiSummaryVO;
import com.studyhub.app.service.impl.AiSummaryServiceImpl;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.event.DocumentPublishedEvent;
import com.studyhub.domain.model.AiSummary;
import com.studyhub.domain.model.AsyncTask;
import com.studyhub.domain.model.CircleTopic;
import com.studyhub.domain.model.ContentComment;
import com.studyhub.domain.model.StudyCircle;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.AiGatewayClient;
import com.studyhub.domain.port.AiGatewayClient.AiUsage;
import com.studyhub.domain.port.AiGatewayClient.SummaryResult;
import com.studyhub.domain.port.AiSummaryRepository;
import com.studyhub.domain.port.CircleRepository;
import com.studyhub.domain.port.CommentRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.TopicRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiSummaryServiceTest {

    @Mock private AiSummaryRepository aiSummaryRepository;
    @Mock private AiGatewayClient aiGatewayClient;
    @Mock private DocumentRepository documentRepository;
    @Mock private CircleRepository circleRepository;
    @Mock private TopicRepository topicRepository;
    @Mock private CommentRepository commentRepository;
    @Mock private AsyncTaskService asyncTaskService;
    @Mock private PlatformTransactionManager transactionManager;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private AiSummaryService service;

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        service = new AiSummaryServiceImpl(aiSummaryRepository, aiGatewayClient, documentRepository,
                circleRepository, topicRepository, commentRepository, asyncTaskService, objectMapper,
                transactionManager);
    }

    @Test
    void documentPublishedCreatesTaskWithStableDocumentVersionKey() {
        StudyDocument document = document("doc-1", 1L, DocStatus.PUBLISHED.getCode());
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(document));
        when(asyncTaskService.create(eq("AI_SUMMARY"), eq(10L), anyString(), anyString(), eq(3)))
                .thenReturn(AsyncTask.builder().id("job-doc").build());
        DocumentPublishedEvent event = new DocumentPublishedEvent("doc-1", 10L, "标题", "分类", null,
                1L, Instant.now());

        service.createDocumentSummaryTask(event);
        service.createDocumentSummaryTask(event);

        verify(asyncTaskService, times(2)).create(eq("AI_SUMMARY"), eq(10L),
                eq("document-summary:doc-1:1"), anyString(), eq(3));
    }

    @Test
    void documentPublishedSkipsTaskWhenVersionAlreadyChanged() {
        when(documentRepository.findById("doc-1"))
                .thenReturn(Optional.of(document("doc-1", 2L, DocStatus.PUBLISHED.getCode())));
        DocumentPublishedEvent event = new DocumentPublishedEvent("doc-1", 10L, "标题", "分类", null,
                1L, Instant.now());

        service.createDocumentSummaryTask(event);

        verifyNoInteractions(asyncTaskService);
    }

    @Test
    void documentSummaryPersistsUsageAndUpdatesCurrentDocument() {
        StudyDocument document = document("doc-1", 1L, DocStatus.PUBLISHED.getCode());
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(document));
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(document));
        AiUsage usage = new AiUsage("summary-model", 50, 15, 65, "PROVIDER", 700);
        when(aiGatewayClient.summarize(eq("DOCUMENT"), eq("doc-1"), eq("标题"), eq("正文"), any(), eq(500)))
                .thenReturn(new SummaryResult("AI 摘要", usage));
        when(documentRepository.updateAiSummaryIfCurrent("doc-1", 1L, "AI 摘要")).thenReturn(1);
        AtomicReference<AiSummary> stored = stubStoredSummary();
        AsyncTask task = task("{\"targetType\":\"DOCUMENT\",\"targetId\":\"doc-1\",\"sourceVersion\":\"1\"}");

        service.executeTask(task);

        ArgumentCaptor<AiSummary> summary = ArgumentCaptor.forClass(AiSummary.class);
        verify(aiSummaryRepository).insertIgnore(summary.capture());
        assertEquals("SUCCEEDED", stored.get().getStatus());
        assertEquals("summary-model", stored.get().getModelName());
        assertEquals(65, stored.get().getTotalTokens());
        verify(documentRepository).updateAiSummaryIfCurrent("doc-1", 1L, "AI 摘要");
        verify(asyncTaskService).succeed(eq(task), any());
    }

    @Test
    void staleDocumentVersionNeverCallsAiOrOverwritesDocument() {
        StudyDocument document = document("doc-1", 2L, DocStatus.PUBLISHED.getCode());
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(document));
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(document));
        AtomicReference<AiSummary> stored = stubStoredSummary();
        AsyncTask task = task("{\"targetType\":\"DOCUMENT\",\"targetId\":\"doc-1\",\"sourceVersion\":\"1\"}");

        service.executeTask(task);

        assertEquals("STALE", stored.get().getStatus());
        verifyNoInteractions(aiGatewayClient);
        verify(documentRepository, never()).updateAiSummaryIfCurrent(anyString(), anyLong(), anyString());
        verify(asyncTaskService).succeed(eq(task), any());
    }

    @Test
    void circleSummaryRequiresMembershipUnlessAdmin() {
        StudyCircle circle = circle("cir-1");
        when(circleRepository.findById("cir-1")).thenReturn(Optional.of(circle));
        when(circleRepository.isMember("cir-1", 20L)).thenReturn(false);

        BizException ex = assertThrows(BizException.class,
                () -> service.createSummary(user(20L, RolePolicy.MEMBER), "CIRCLE", "cir-1", null));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> service.getLatestCircleSummary(user(20L, RolePolicy.MEMBER), "cir-1")).getErrorCode());
        verifyNoInteractions(asyncTaskService);
        verifyNoInteractions(aiSummaryRepository);

        when(topicRepository.listByCircle("cir-1")).thenReturn(List.of());
        when(asyncTaskService.create(eq("AI_SUMMARY"), eq(1L), anyString(), anyString(), eq(3)))
                .thenReturn(AsyncTask.builder().id("job-admin").build());

        AsyncTaskAcceptedVO accepted = service.createSummary(user(1L, RolePolicy.ADMIN), "CIRCLE", "cir-1", null);
        assertEquals("job-admin", accepted.getJobId());
    }

    @Test
    void emptyCircleCanBeSummarizedAndQueried() throws Exception {
        StudyCircle circle = circle("cir-1");
        when(circleRepository.findById("cir-1")).thenReturn(Optional.of(circle));
        when(circleRepository.findByIdForUpdate("cir-1")).thenReturn(Optional.of(circle));
        when(circleRepository.isMember("cir-1", 20L)).thenReturn(true);
        when(topicRepository.listByCircle("cir-1")).thenReturn(List.of());
        when(commentRepository.listByTargets(eq(1), anyCollection())).thenReturn(List.of());
        AsyncTask task = AsyncTask.builder().id("job-circle").type("AI_SUMMARY").status("RUNNING")
                .createdBy(20L).build();
        when(asyncTaskService.create(eq("AI_SUMMARY"), eq(20L), anyString(), anyString(), eq(3)))
                .thenAnswer(invocation -> {
                    task.setPayloadJson(invocation.getArgument(3));
                    return task;
                });
        AiUsage usage = new AiUsage("circle-model", 90, 25, 115, "PROVIDER", 900);
        when(aiGatewayClient.summarize(eq("CIRCLE"), eq("cir-1"), eq("圈子"), anyString(), any(), eq(2000)))
                .thenReturn(new SummaryResult("空圈子说明", usage));
        AtomicReference<AiSummary> stored = stubStoredSummary();

        AsyncTaskAcceptedVO accepted = service.createSummary(user(20L, RolePolicy.MEMBER), "CIRCLE", "cir-1", null);
        assertEquals("/api/v1/ai/summaries/job-circle", accepted.getStatusUrl());
        JsonNode payload = objectMapper.readTree(task.getPayloadJson());
        assertEquals(64, payload.path("sourceVersion").asText().length());
        service.executeTask(task);

        ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).summarize(eq("CIRCLE"), eq("cir-1"), eq("圈子"), content.capture(), any(), eq(2000));
        assertTrue(content.getValue().contains("暂无话题或评论"));
        assertEquals("SUCCEEDED", stored.get().getStatus());
        when(aiSummaryRepository.findLatestSucceeded("CIRCLE", "cir-1"))
                .thenAnswer(invocation -> Optional.of(stored.get()));
        AiSummaryVO latest = service.getLatestCircleSummary(user(20L, RolePolicy.MEMBER), "cir-1");
        assertEquals("空圈子说明", latest.getSummaryMd());
        assertEquals(115, latest.getUsage().totalTokens());
        assertEquals("空圈子说明", service.getLatestCircleSummary(user(1L, RolePolicy.ADMIN), "cir-1").getSummaryMd());
    }

    @Test
    void circleSourceVersionChangesWhenCommentsChange() {
        StudyCircle circle = circle("cir-1");
        CircleTopic topic = CircleTopic.builder().id("top-1").circleId("cir-1").title("话题")
                .contentMd("内容").updatedAt(LocalDateTime.now()).build();
        ContentComment comment = ContentComment.builder().id("cmt-1").targetType(1).targetId("top-1")
                .content("评论").createdAt(LocalDateTime.now()).isDeleted(false).build();
        when(circleRepository.findById("cir-1")).thenReturn(Optional.of(circle));
        when(circleRepository.isMember("cir-1", 20L)).thenReturn(true);
        when(topicRepository.listByCircle("cir-1")).thenReturn(List.of(topic));
        when(commentRepository.listByTargets(eq(1), anyCollection())).thenReturn(List.of(), List.of(comment));
        when(asyncTaskService.create(eq("AI_SUMMARY"), eq(20L), anyString(), anyString(), eq(3)))
                .thenReturn(AsyncTask.builder().id("job").build());

        service.createSummary(user(20L, RolePolicy.MEMBER), "CIRCLE", "cir-1", null);
        service.createSummary(user(20L, RolePolicy.MEMBER), "CIRCLE", "cir-1", null);

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(asyncTaskService, times(2)).create(eq("AI_SUMMARY"), eq(20L), keys.capture(), anyString(), eq(3));
        assertNotEquals(keys.getAllValues().get(0), keys.getAllValues().get(1));
    }

    @Test
    void summaryJobChecksCreatorAndReturnsSummaryUsage() {
        AsyncTask task = task("{\"targetType\":\"CIRCLE\",\"targetId\":\"cir-1\",\"sourceVersion\":\"v1\"}");
        task.setCreatedBy(20L);
        task.setStatus("SUCCEEDED");
        when(asyncTaskService.findById("job-1")).thenReturn(Optional.of(task));
        when(circleRepository.findById("cir-1")).thenReturn(Optional.of(circle("cir-1")));
        when(circleRepository.isMember("cir-1", 20L)).thenReturn(true, false);
        AiSummary summary = AiSummary.builder().id("ais-1").targetType("CIRCLE").targetId("cir-1")
                .sourceVersion("v1").summaryMd("总结").status("SUCCEEDED").taskId("job-1")
                .modelName("model").promptTokens(10).completionTokens(5).totalTokens(15)
                .usageSource("PROVIDER").latencyMs(100).build();
        when(aiSummaryRepository.findByTaskId("job-1")).thenReturn(Optional.of(summary));

        assertThrows(BizException.class, () -> service.getSummaryJob(user(21L, RolePolicy.MEMBER), "job-1"));
        TestAuthenticatedUser creator = user(20L, RolePolicy.MEMBER);
        AiSummaryJobVO result = service.getSummaryJob(creator, "job-1");
        assertEquals("总结", result.getSummaryMd());
        assertEquals(15, result.getUsage().totalTokens());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> service.getSummaryJob(creator, "job-1")).getErrorCode());
        verify(aiSummaryRepository).findByTaskId("job-1");
    }

    @Test
    void documentSummaryListenerRunsAfterCommit() throws Exception {
        AiSummaryService summaryService = mock(AiSummaryService.class);
        AiSummaryTaskListener listener = new AiSummaryTaskListener(summaryService);
        DocumentPublishedEvent event = new DocumentPublishedEvent("doc-1", 10L, "标题", "分类", null,
                1L, Instant.now());

        listener.onDocumentPublished(event);

        verify(summaryService).createDocumentSummaryTask(event);
        TransactionalEventListener annotation = AiSummaryTaskListener.class
                .getMethod("onDocumentPublished", DocumentPublishedEvent.class)
                .getAnnotation(TransactionalEventListener.class);
        assertEquals(TransactionPhase.AFTER_COMMIT, annotation.phase());
    }

    private AtomicReference<AiSummary> stubStoredSummary() {
        AtomicReference<AiSummary> stored = new AtomicReference<>();
        when(aiSummaryRepository.insertIgnore(any())).thenAnswer(invocation -> {
            stored.set(invocation.getArgument(0));
            return 1;
        });
        when(aiSummaryRepository.findByTargetAndVersion(anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get()));
        return stored;
    }

    private StudyDocument document(String id, long version, int status) {
        return StudyDocument.builder().id(id).authorId(10L).title("标题").summary("").summarySource("RULE")
                .contentMd("正文").category("分类").status(status).version(version).build();
    }

    private StudyCircle circle(String id) {
        return StudyCircle.builder().id(id).name("圈子").description("描述").ownerId(1L)
                .updatedAt(LocalDateTime.of(2026, 11, 30, 10, 0)).build();
    }

    private AsyncTask task(String payload) {
        return AsyncTask.builder().id("job-1").type("AI_SUMMARY").status("RUNNING").createdBy(10L)
                .payloadJson(payload).build();
    }

    private TestAuthenticatedUser user(long id, String role) {
        return new TestAuthenticatedUser(id, "user", "jti", Instant.now().plusSeconds(60), List.of(role), List.of());
    }
}
