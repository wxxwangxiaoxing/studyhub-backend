package com.studyhub.app.service.impl;

import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.ai.AiChatMessageVO;
import com.studyhub.app.dto.ai.AiChatSessionVO;
import com.studyhub.app.dto.ai.ChatRequest;
import com.studyhub.app.dto.ai.CreateSessionRequest;
import com.studyhub.app.dto.ai.HotNewsAgentLogVO;
import com.studyhub.app.dto.ai.OrganizeDocumentVO;
import com.studyhub.app.dto.ai.SpeedReadRequest;
import com.studyhub.app.dto.dict.DictItemVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.service.AiService;
import com.studyhub.app.service.AsyncTaskService;
import com.studyhub.app.service.DictService;
import com.studyhub.app.service.RagRetrievalService;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.constant.AiConstants;
import com.studyhub.common.constant.AttachmentConstants;
import com.studyhub.common.constant.DictConstants;
import com.studyhub.common.constant.DocConstants;
import com.studyhub.app.service.AuditLogRecorder;
import com.studyhub.app.util.UrlPolicy;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.constant.AdminConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.common.util.FileMagicValidator;
import com.studyhub.domain.enums.AsyncTaskType;
import com.studyhub.domain.model.AsyncTask;
import com.studyhub.domain.model.AiChatMessage;
import com.studyhub.domain.model.AiChatSession;
import com.studyhub.domain.model.HotNewsAgentLog;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.AiChatRepository;
import com.studyhub.domain.port.AiGatewayClient;
import com.studyhub.domain.port.AiGatewayClient.AiUsage;
import com.studyhub.domain.port.DocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * AI 助手会话管理、Python FastAPI 代理与文档重索引服务实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiServiceImpl implements AiService {

    private final AiChatRepository aiChatRepository;
    private final AiGatewayClient aiGatewayClient;
    private final DocumentRepository documentRepository;
    private final AsyncTaskService asyncTaskService;
    private final RagRetrievalService ragRetrievalService;
    private final ObjectMapper objectMapper;
    private final DictService dictService;
    private final AuditLogRecorder auditLogRecorder;
    @Qualifier("aiStreamExecutor")
    private final Executor aiStreamExecutor;

    @Override
    public List<AiChatSessionVO> listSessions(Long userId) {
        return aiChatRepository.listSessionsByUser(userId).stream()
                .map(this::toSessionVO)
                .toList();
    }

    @Override
    public AiChatSessionVO createSession(Long userId, CreateSessionRequest request) {
        String id = "ais-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        String title = request.getTitle() == null || request.getTitle().isBlank()
                ? AiConstants.DEFAULT_SESSION_TITLE : request.getTitle().trim();
        String scope = request.getScope() == null || request.getScope().isBlank()
                ? AiConstants.DEFAULT_SCOPE : request.getScope().trim();
        scope = scope.regionMatches(true, 0, "DOC:", 0, 4)
                ? "DOC:" + scope.substring(4).trim() : scope.toUpperCase(Locale.ROOT);

        AiChatSession session = AiChatSession.builder()
                .id(id)
                .userId(userId)
                .title(title)
                .scope(scope)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        aiChatRepository.insertSession(session);
        return toSessionVO(session);
    }

    @Override
    public List<AiChatMessageVO> listMessages(Long userId, String sessionId) {
        requireOwnedSession(userId, sessionId);
        return aiChatRepository.listMessagesBySession(sessionId).stream()
                .map(this::toMessageVO)
                .toList();
    }

    @Override
    public void deleteSession(Long userId, String sessionId) {
        requireOwnedSession(userId, sessionId);
        aiChatRepository.deleteSession(sessionId, userId);
    }

    @Override
    public SseEmitter streamChat(Long userId, String sessionId, ChatRequest request) {
        AiChatSession session = requireOwnedSession(userId, sessionId);
        List<AiGatewayClient.ChatTurn> history = currentHistory(aiChatRepository.listMessagesBySession(sessionId));

        AiChatMessage userMsg = AiChatMessage.builder()
                .id("aim-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14))
                .sessionId(sessionId)
                .role(AiConstants.ROLE_USER)
                .content(request.getMessage().trim())
                .citationsJson("[]")
                .feedback(0)
                .createdAt(LocalDateTime.now())
                .build();
        aiChatRepository.insertMessage(userMsg);

        return submitStream(emitter -> {
            List<AiGatewayClient.RagHit> citations = ragRetrievalService.forChat(userMsg.getContent(), session.getScope());
            AiGatewayClient.ChatCompletionResult result = aiGatewayClient.streamChat(
                    userMsg.getContent(),
                    session.getScope(),
                    history,
                    citations,
                    delta -> sendSseEvent(emitter, "delta", Map.of("text", delta)),
                    () -> sendSseEvent(emitter, "reset", Map.of()),
                    error -> sendSseEvent(emitter, "error", Map.of("message", error))
            );

            AiChatMessage assistantMsg = AiChatMessage.builder()
                    .id("aim-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14))
                    .sessionId(sessionId)
                    .role(AiConstants.ROLE_ASSISTANT)
                    .content(result.fullContent())
                    .citationsJson(result.citationsJson())
                    .feedback(0)
                    .modelName(result.usage() == null ? null : result.usage().model())
                    .promptTokens(result.usage() == null ? null : result.usage().promptTokens())
                    .completionTokens(result.usage() == null ? null : result.usage().completionTokens())
                    .totalTokens(result.usage() == null ? null : result.usage().totalTokens())
                    .usageSource(result.usage() == null ? null : result.usage().source())
                    .llmLatencyMs(result.usage() == null ? null : result.usage().latencyMs())
                    .createdAt(LocalDateTime.now())
                    .build();
            aiChatRepository.insertMessage(assistantMsg);
            aiChatRepository.touchSession(sessionId);

            if (result.citationsJson() != null && !result.citationsJson().isBlank() && !"[]".equals(result.citationsJson().trim())) {
                try {
                    sendSseEvent(emitter, "citations", Map.of("items", publicCitations(result.citationsJson())));
                } catch (IOException ex) {
                    log.warn("AI 引用序列化失败，会话 {}", sessionId, ex);
                }
            }
            if (result.usage() != null) {
                sendSseEvent(emitter, "usage", result.usage());
            }
            sendSseEvent(emitter, "done", Map.of("messageId", assistantMsg.getId()));
        });
    }

    @Override
    public void updateFeedback(Long userId, String messageId, int feedback) {
        if (feedback < 0 || feedback > 2) {
            throw new BizException(ErrorCode.BAD_REQUEST, AiConstants.MSG_INVALID_FEEDBACK);
        }
        AiChatMessage msg = aiChatRepository.findMessageById(messageId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, AiConstants.MSG_MESSAGE_NOT_FOUND));
        requireOwnedSession(userId, msg.getSessionId());
        aiChatRepository.updateMessageFeedback(messageId, feedback);
    }

    @Override
    public SseEmitter streamSpeedRead(SpeedReadRequest request) {
        String url = UrlPolicy.requireWebUrl(request.getUrl(), false, "资讯链接必须是有效的 HTTP/HTTPS URL");
        return submitStream(emitter -> {
            aiGatewayClient.streamSpeedRead(
                    request.getNewsId(),
                    request.getTitle(),
                    url,
                    delta -> sendSseEvent(emitter, "delta", Map.of("text", delta))
            );
            sendSseEvent(emitter, "done", Map.of("newsId", request.getNewsId()));
        });
    }

    @Override
    public OrganizeDocumentVO organizeDocument(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请上传待整理的资料文件");
        }
        if (file.getSize() > AttachmentConstants.MAX_PDF_BYTES) {
            throw new BizException(ErrorCode.PAYLOAD_TOO_LARGE, AttachmentConstants.MSG_SIZE_EXCEEDED);
        }
        String filename = file.getOriginalFilename() == null ? "document.md" : file.getOriginalFilename();
        String baseName = Paths.get(filename).getFileName().toString().toLowerCase(Locale.ROOT);
        if (!baseName.endsWith(".pdf") && !baseName.endsWith(".md") && !baseName.endsWith(".txt")) {
            throw new BizException(ErrorCode.BAD_REQUEST, AiConstants.MSG_ORGANIZE_EXT_NOT_ALLOWED);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "读取上传资料失败");
        }
        if (baseName.endsWith(".pdf")) {
            FileMagicValidator.validateMagicBytes("pdf", bytes);
        }

        List<DictItemVO> categoryItems = dictService.listActiveByType(DictConstants.DOC_CATEGORY);
        List<String> allowedCategories = categoryItems.stream()
                .map(DictItemVO::getDictLabel)
                .toList();
        String defaultCategory = categoryItems.stream()
                .filter(item -> Boolean.TRUE.equals(item.getIsDefault()))
                .map(DictItemVO::getDictLabel)
                .findFirst()
                .orElse(DictConstants.UNCATEGORIZED_LABEL);
        AiGatewayClient.OrganizeDraftResult result = aiGatewayClient.organizeDocument(
                filename, bytes, file.getContentType(), allowedCategories, defaultCategory);
        return OrganizeDocumentVO.builder()
                .suggestedTitle(result.suggestedTitle())
                .suggestedSummary(result.suggestedSummary())
                .suggestedCategory(result.suggestedCategory())
                .suggestedTags(result.suggestedTags())
                .contentMd(result.contentMd())
                .usage(result.usage())
                .build();
    }

    @Override
    public PageResult<HotNewsAgentLogVO> listAgentLogs(PageQuery pageQuery) {
        PageResult<HotNewsAgentLog> page = aiChatRepository.pageAgentLogs(pageQuery);
        List<HotNewsAgentLogVO> items = page.getItems().stream().map(item -> HotNewsAgentLogVO.builder()
                .id(item.getId())
                .triggeredBy(item.getTriggeredBy() != null && item.getTriggeredBy() == 1 ? "MANUAL" : "CRON")
                .startedAt(item.getStartedAt())
                .durationMs(item.getDurationMs())
                .fetchedRaw(item.getFetchedRaw())
                .publishedCount(item.getPublishedCount())
                .tokensUsed(item.getTokensUsed())
                .modelName(item.getModelName())
                .promptTokens(item.getPromptTokens())
                .completionTokens(item.getCompletionTokens())
                .totalTokens(item.getTotalTokens())
                .usageSource(item.getUsageSource())
                .llmLatencyMs(item.getLlmLatencyMs())
                .status(switch (item.getStatus() == null ? -1 : item.getStatus()) {
                    case 0 -> "SUCCESS";
                    case 1 -> "PARTIAL";
                    case 2 -> "FAILED";
                    case 3 -> "RUNNING";
                    default -> "FAILED";
                })
                .message(item.getMessage())
                .build()).toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AsyncTaskAcceptedVO reindexDocument(AuthenticatedUser admin, String docId, String clientIp,
                                               String idempotencyKey) {
        StudyDocument doc = documentRepository.findById(docId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, DocConstants.MSG_DOC_NOT_FOUND));
        AsyncTask task = asyncTaskService.create(AsyncTaskType.RAG_REINDEX.name(), admin.getUserId(),
                idempotencyKey, toJson(Map.of("documentId", doc.getId())), 3);
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_RAG_REINDEX, "DOCUMENT:" + docId,
                null, Map.of("jobId", task.getId(), "status", "QUEUED"), null, clientIp);
        return AsyncTaskAcceptedVO.of(task.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AsyncTaskAcceptedVO rebuildAllRagIndexes(AuthenticatedUser admin, String clientIp,
                                                   String idempotencyKey) {
        AsyncTask task = asyncTaskService.create(AsyncTaskType.RAG_REBUILD.name(), admin.getUserId(),
                idempotencyKey, "{}", 3);
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_RAG_REBUILD, "RAG:ALL",
                null, Map.of("jobId", task.getId(), "status", "QUEUED"), null, clientIp);
        return AsyncTaskAcceptedVO.of(task.getId());
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "异步任务参数序列化失败");
        }
    }

    private List<AiGatewayClient.ChatTurn> currentHistory(List<AiChatMessage> messages) {
        List<AiChatMessage> recent = messages.subList(Math.max(0, messages.size() - 16), messages.size());
        // 历史文本始终保留；引用有效性由检索层按当前 revision 过滤，避免文档更新后上下文整段丢失。
        return recent.stream()
                .map(message -> new AiGatewayClient.ChatTurn(message.getRole(), message.getContent()))
                .toList();
    }

    private List<Map<String, Object>> publicCitations(String json) throws IOException {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        List<Map<String, Object>> items = objectMapper.readValue(json, new TypeReference<>() {});
        if (items == null) return List.of();
        items.forEach(item -> item.remove("revision"));
        return items;
    }

    private AiChatSession requireOwnedSession(Long userId, String sessionId) {
        AiChatSession session = aiChatRepository.findSessionById(sessionId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, AiConstants.MSG_SESSION_NOT_FOUND));
        if (!session.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, AiConstants.MSG_SESSION_NOT_FOUND);
        }
        return session;
    }

    private SseEmitter submitStream(Consumer<SseEmitter> streamTask) {
        SseEmitter emitter = new SseEmitter(60_000L);
        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicReference<Thread> worker = new AtomicReference<>();
        emitter.onCompletion(() -> finished.set(true));
        emitter.onTimeout(() -> {
            finished.set(true);
            Thread thread = worker.get();
            if (thread != null) {
                thread.interrupt();
            }
            emitter.completeWithError(new BizException(ErrorCode.INTERNAL_ERROR, "AI 请求超时"));
        });
        try {
            aiStreamExecutor.execute(() -> {
                worker.set(Thread.currentThread());
                try {
                    streamTask.accept(emitter);
                    if (finished.compareAndSet(false, true)) {
                        emitter.complete();
                    }
                } catch (Exception ex) {
                    log.warn("AI 流式请求失败", ex);
                    if (finished.compareAndSet(false, true)) {
                        try {
                            sendSseEvent(emitter, "error", Map.of("message", "AI 服务暂时不可用，请稍后重试"));
                        } catch (RuntimeException ignored) {
                            log.debug("AI 错误事件发送失败");
                        }
                        emitter.complete();
                    }
                } finally {
                    worker.set(null);
                }
            });
        } catch (RuntimeException ex) {
            finished.set(true);
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    private void sendSseEvent(SseEmitter emitter, String eventName, Object payload) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(payload));
        } catch (IOException ex) {
            throw new IllegalStateException("SSE 连接已关闭", ex);
        } catch (IllegalStateException ex) {
            throw new IllegalStateException("SSE 连接已完成", ex);
        }
    }

    private AiChatSessionVO toSessionVO(AiChatSession s) {
        return AiChatSessionVO.builder()
                .id(s.getId())
                .title(s.getTitle())
                .scope(s.getScope())
                .createdAt(s.getCreatedAt())
                .updatedAt(s.getUpdatedAt())
                .build();
    }

    private AiChatMessageVO toMessageVO(AiChatMessage m) {
        return AiChatMessageVO.builder()
                .id(m.getId())
                .sessionId(m.getSessionId())
                .role(m.getRole())
                .content(m.getContent())
                .citationsJson(publicCitationJson(m.getCitationsJson()))
                .feedback(m.getFeedback())
                .modelName(m.getModelName())
                .promptTokens(m.getPromptTokens())
                .completionTokens(m.getCompletionTokens())
                .totalTokens(m.getTotalTokens())
                .usageSource(m.getUsageSource())
                .llmLatencyMs(m.getLlmLatencyMs())
                .usage(toUsage(m))
                .createdAt(m.getCreatedAt())
                .build();
    }

    private AiUsage toUsage(AiChatMessage message) {
        if (message.getModelName() == null && message.getPromptTokens() == null
                && message.getCompletionTokens() == null && message.getTotalTokens() == null
                && message.getUsageSource() == null && message.getLlmLatencyMs() == null) {
            return null;
        }
        return new AiUsage(message.getModelName(), message.getPromptTokens(),
                message.getCompletionTokens(), message.getTotalTokens(),
                message.getUsageSource(), message.getLlmLatencyMs());
    }

    private String publicCitationJson(String json) {
        try {
            return objectMapper.writeValueAsString(publicCitations(json));
        } catch (IOException ex) {
            return "[]";
        }
    }
}
