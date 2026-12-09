package com.studyhub.app.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.ai.AiChatSessionVO;
import com.studyhub.app.dto.ai.ChatRequest;
import com.studyhub.app.dto.ai.CreateSessionRequest;
import com.studyhub.app.dto.ai.OrganizeDocumentVO;
import com.studyhub.app.dto.dict.DictItemVO;
import com.studyhub.app.service.impl.AiServiceImpl;
import com.studyhub.app.service.AsyncTaskService;
import com.studyhub.app.service.AuditLogRecorder;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.DictConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.model.AsyncTask;
import com.studyhub.domain.model.AiChatMessage;
import com.studyhub.domain.model.AiChatSession;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.AiChatRepository;
import com.studyhub.domain.port.AiGatewayClient;
import com.studyhub.domain.port.AiGatewayClient.AiUsage;
import com.studyhub.domain.port.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiServiceTest {

    @Mock
    private AiChatRepository aiChatRepository;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private AsyncTaskService asyncTaskService;
    @Mock
    private RagRetrievalService ragRetrievalService;
    @Mock
    private DictService dictService;
    @Mock
    private AuditLogRecorder auditLogRecorder;

    private AiService aiService;

    @BeforeEach
    void setUp() {
        aiService = new AiServiceImpl(aiChatRepository, aiGatewayClient, documentRepository,
                asyncTaskService, ragRetrievalService, new ObjectMapper(), dictService, auditLogRecorder, Runnable::run);
    }

    @Test
    void createSessionAndStreamChatPersistsBothTurns() {
        CreateSessionRequest createReq = new CreateSessionRequest();
        createReq.setTitle("架构答疑");
        createReq.setScope("DOCS");

        AiChatSessionVO sessionVO = aiService.createSession(102L, createReq);
        assertEquals("架构答疑", sessionVO.getTitle());
        verify(aiChatRepository).insertSession(any(AiChatSession.class));

        AiChatSession stored = AiChatSession.builder().id(sessionVO.getId()).userId(102L).scope("DOCS").build();
        when(aiChatRepository.findSessionById(sessionVO.getId())).thenReturn(Optional.of(stored));
        when(aiChatRepository.listMessagesBySession(sessionVO.getId())).thenReturn(List.of());
        AiUsage usage = new AiUsage("chat-model", 100, 20, 120, "PROVIDER", 800);
        when(aiGatewayClient.streamChat(eq("Spring 怎么分层？"), eq("DOCS"), any(), any(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    invocation.<Runnable>getArgument(5).run();
                    return new AiGatewayClient.ChatCompletionResult("分四层。", "[]", usage);
                });

        ChatRequest chatReq = new ChatRequest();
        chatReq.setMessage("Spring 怎么分层？");
        SseEmitter emitter = aiService.streamChat(102L, sessionVO.getId(), chatReq);

        assertNotNull(emitter);
        ArgumentCaptor<AiChatMessage> messages = ArgumentCaptor.forClass(AiChatMessage.class);
        verify(aiChatRepository, times(2)).insertMessage(messages.capture());
        AiChatMessage assistant = messages.getAllValues().stream()
                .filter(message -> "assistant".equals(message.getRole())).findFirst().orElseThrow();
        assertEquals("chat-model", assistant.getModelName());
        assertEquals(100, assistant.getPromptTokens());
        assertEquals(20, assistant.getCompletionTokens());
        assertEquals(120, assistant.getTotalTokens());
        assertEquals("PROVIDER", assistant.getUsageSource());
        assertEquals(800, assistant.getLlmLatencyMs());
        verify(aiChatRepository).touchSession(sessionVO.getId());
    }

    @Test
    void listMessagesBlocksOtherUsersSession() {
        when(aiChatRepository.findSessionById("ais-1"))
                .thenReturn(Optional.of(AiChatSession.builder().id("ais-1").userId(101L).build()));

        BizException ex = assertThrows(BizException.class, () -> aiService.listMessages(102L, "ais-1"));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void organizeDocumentValidatesExtensionAndMagicBytes() {
        MockMultipartFile svg = new MockMultipartFile("file", "evil.svg", "image/svg+xml", "<svg/>".getBytes());
        BizException extEx = assertThrows(BizException.class, () -> aiService.organizeDocument(svg));
        assertEquals(ErrorCode.BAD_REQUEST, extEx.getErrorCode());

        MockMultipartFile fakePdf = new MockMultipartFile("file", "fake.pdf", "application/pdf", "not-pdf".getBytes());
        BizException magicEx = assertThrows(BizException.class, () -> aiService.organizeDocument(fakePdf));
        assertEquals(ErrorCode.BAD_REQUEST, magicEx.getErrorCode());

        MockMultipartFile md = new MockMultipartFile("file", "notes.md", "text/markdown",
                "# 笔记\n\n内容".getBytes(StandardCharsets.UTF_8));
        when(dictService.listActiveByType(DictConstants.DOC_CATEGORY)).thenReturn(List.of(
                DictItemVO.builder().dictLabel("后端架构").isDefault(false).build(),
                DictItemVO.builder().dictLabel("未分类").isDefault(true).build()
        ));
        AiUsage usage = new AiUsage("organize-model", 80, 10, 90, "PROVIDER", 600);
        when(aiGatewayClient.organizeDocument(eq("notes.md"), any(), any(), any(), eq("未分类")))
                .thenReturn(new AiGatewayClient.OrganizeDraftResult("笔记", "摘要", "后端架构", List.of("AI整理"), "# 笔记\n\n内容", usage));

        OrganizeDocumentVO vo = aiService.organizeDocument(md);
        assertEquals("笔记", vo.getSuggestedTitle());
        assertEquals(usage, vo.getUsage());
    }

    @Test
    void reindexDocumentCreatesAsyncTaskWithoutRunningInline() {
        StudyDocument doc = StudyDocument.builder().id("doc-1").authorId(101L).title("T").category("后端架构").build();
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(doc));
        when(asyncTaskService.create(eq("RAG_REINDEX"), eq(1L), eq("idem-1"), any(), eq(3)))
                .thenReturn(AsyncTask.builder().id("job-1").build());
        AuthenticatedUser admin = new TestAuthenticatedUser(1L, "admin", "jti",
                java.time.Instant.now().plusSeconds(60), List.of(RolePolicy.ADMIN), List.of());

        AsyncTaskAcceptedVO accepted = aiService.reindexDocument(admin, "doc-1", "127.0.0.1", "idem-1");

        assertEquals("job-1", accepted.getJobId());
        assertEquals("/api/v1/admin/ai/tasks/job-1", accepted.getStatusUrl());
        verify(asyncTaskService).create(eq("RAG_REINDEX"), eq(1L), eq("idem-1"), any(), eq(3));
        verify(auditLogRecorder).record(eq(1L), any(), any(), any(), any(), any(), any());
    }
}
