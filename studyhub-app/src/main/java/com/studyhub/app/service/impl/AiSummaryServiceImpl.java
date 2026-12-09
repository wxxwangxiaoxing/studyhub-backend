package com.studyhub.app.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.ai.AiSummaryJobVO;
import com.studyhub.app.dto.ai.AiSummaryVO;
import com.studyhub.app.service.AiSummaryService;
import com.studyhub.app.service.AsyncTaskService;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.CircleConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.AiSummaryStatus;
import com.studyhub.domain.enums.AiTargetType;
import com.studyhub.domain.enums.AsyncTaskStatus;
import com.studyhub.domain.enums.AsyncTaskType;
import com.studyhub.domain.enums.CommentTargetType;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 文档自动摘要与圈子讨论总结实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiSummaryServiceImpl implements AiSummaryService {

    private static final int DOCUMENT_SUMMARY_MAX_CHARS = 500;
    private static final int CIRCLE_SUMMARY_MAX_CHARS = 2000;

    private final AiSummaryRepository aiSummaryRepository;
    private final AiGatewayClient aiGatewayClient;
    private final DocumentRepository documentRepository;
    private final CircleRepository circleRepository;
    private final TopicRepository topicRepository;
    private final CommentRepository commentRepository;
    private final AsyncTaskService asyncTaskService;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createDocumentSummaryTask(DocumentPublishedEvent event) {
        if (event.documentId() == null || event.version() == null || event.authorId() == null) {
            return;
        }
        StudyDocument document = documentRepository.findById(event.documentId()).orElse(null);
        if (!isCurrentPublishedDocument(document, event.version())) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("targetType", AiTargetType.DOCUMENT.name());
        payload.put("targetId", event.documentId());
        payload.put("sourceVersion", event.version().toString());
        asyncTaskService.create(AsyncTaskType.AI_SUMMARY.name(), event.authorId(),
                "document-summary:" + event.documentId() + ":" + event.version(), toJson(payload), 3);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AsyncTaskAcceptedVO createSummary(AuthenticatedUser user, String targetType, String targetId,
                                            String idempotencyKey) {
        AiTargetType resolvedType;
        try {
            resolvedType = AiTargetType.valueOf(targetType.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (RuntimeException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的 AI 总结目标类型");
        }
        if (resolvedType != AiTargetType.CIRCLE) {
            throw new BizException(ErrorCode.BAD_REQUEST, "当前仅支持创建圈子讨论总结");
        }
        StudyCircle circle = requireCircleSummaryAccess(user, targetId);

        CircleSummarySnapshot snapshot = assembleCircleSummary(circle);
        String normalizedKey = idempotencyKey == null || idempotencyKey.isBlank()
                ? "circle-summary:" + targetId + ":" + snapshot.sourceVersion()
                : idempotencyKey.trim();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("targetType", AiTargetType.CIRCLE.name());
        payload.put("targetId", targetId);
        payload.put("sourceVersion", snapshot.sourceVersion());
        AsyncTask task = asyncTaskService.create(AsyncTaskType.AI_SUMMARY.name(), user.getUserId(),
                normalizedKey, toJson(payload), 3);
        return AsyncTaskAcceptedVO.of(task.getId(), "/api/v1/ai/summaries/" + task.getId());
    }

    @Override
    public AiSummaryJobVO getSummaryJob(AuthenticatedUser user, String jobId) {
        AsyncTask task = asyncTaskService.findById(jobId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "AI 总结任务不存在"));
        if (!AsyncTaskType.AI_SUMMARY.name().equals(task.getType())) {
            throw new BizException(ErrorCode.NOT_FOUND, "AI 总结任务不存在");
        }
        if (user == null || !Objects.equals(task.getCreatedBy(), user.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能查询本人创建的 AI 总结任务");
        }

        String targetType = payloadText(task, "targetType");
        String targetId = payloadText(task, "targetId");
        if (AiTargetType.CIRCLE.name().equals(targetType)) {
            requireCircleSummaryAccess(user, targetId);
        }
        AiSummary summary = aiSummaryRepository.findByTaskId(jobId).or(() -> findSummaryFromPayload(task)).orElse(null);
        return AiSummaryJobVO.builder()
                .jobId(task.getId())
                .type(task.getType())
                .status(mapTaskStatus(task.getStatus()))
                .progress(task.getProgress())
                .attempt(task.getAttempt())
                .maxAttempts(task.getMaxAttempts())
                .errorCode(task.getErrorCode())
                .errorMessage(task.getErrorMessage())
                .targetType(targetType)
                .targetId(targetId)
                .sourceVersion(payloadText(task, "sourceVersion"))
                .summaryStatus(summary == null ? null : summary.getStatus())
                .summaryMd(summary == null ? null : summary.getSummaryMd())
                .usage(summary == null ? null : toUsage(summary))
                .createdAt(task.getCreatedAt())
                .updatedAt(task.getUpdatedAt())
                .build();
    }

    @Override
    public AiSummaryVO getLatestCircleSummary(AuthenticatedUser user, String circleId) {
        requireCircleSummaryAccess(user, circleId);
        AiSummary summary = aiSummaryRepository.findLatestSucceeded(AiTargetType.CIRCLE.name(), circleId).orElse(null);
        return summary == null ? null : toVO(summary);
    }

    private StudyCircle requireCircleSummaryAccess(AuthenticatedUser user, String circleId) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        StudyCircle circle = circleRepository.findById(circleId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CircleConstants.MSG_CIRCLE_NOT_FOUND));
        if (!RolePolicy.isAdmin(user) && !circleRepository.isMember(circleId, user.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, CircleConstants.MSG_NOT_CIRCLE_MEMBER);
        }
        return circle;
    }

    private String mapTaskStatus(String status) {
        return AsyncTaskStatus.DEAD.name().equals(status) ? "FAILED" : status;
    }

    @Override
    public void executeTask(AsyncTask task) {
        JsonNode payload = parsePayload(task.getPayloadJson());
        String targetType = payload.path("targetType").asText("");
        String targetId = payload.path("targetId").asText("");
        String sourceVersion = payload.path("sourceVersion").asText("");
        if (targetType.isBlank() || targetId.isBlank() || sourceVersion.isBlank()) {
            throw new IllegalStateException("AI 总结任务参数无效");
        }
        if (AiTargetType.DOCUMENT.name().equals(targetType)) {
            executeDocumentSummary(task, targetId, sourceVersion);
        } else if (AiTargetType.CIRCLE.name().equals(targetType)) {
            executeCircleSummary(task, targetId, sourceVersion);
        } else {
            throw new IllegalStateException("AI 总结任务目标类型无效");
        }
    }

    private void executeDocumentSummary(AsyncTask task, String documentId, String sourceVersion) {
        long version;
        try {
            version = Long.parseLong(sourceVersion);
        } catch (NumberFormatException ex) {
            throw new IllegalStateException("AI 摘要文档版本无效", ex);
        }
        StudyDocument document = documentRepository.findById(documentId).orElse(null);
        if (!isCurrentPublishedDocument(document, version)) {
            persistDocumentSummary(task, documentId, version, null);
            asyncTaskService.succeed(task, taskResult(AiSummaryStatus.STALE.name(),
                    AiTargetType.DOCUMENT.name(), documentId, sourceVersion));
            return;
        }

        SummaryResult result = aiGatewayClient.summarize(AiTargetType.DOCUMENT.name(), documentId,
                document.getTitle(), document.getContentMd(), List.of(), DOCUMENT_SUMMARY_MAX_CHARS);
        requireSummary(result);
        String status = inTransaction(() -> persistDocumentSummary(task, documentId, version, result));
        asyncTaskService.succeed(task, taskResult(status, AiTargetType.DOCUMENT.name(), documentId, sourceVersion));
    }

    private String persistDocumentSummary(AsyncTask task, String documentId, long version, SummaryResult result) {
        StudyDocument document = documentRepository.findByIdForUpdate(documentId).orElse(null);
        boolean current = isCurrentPublishedDocument(document, version);
        if (current && result == null) {
            throw new IllegalStateException("AI 摘要结果缺失");
        }
        AiSummary summary = saveSummary(task, AiTargetType.DOCUMENT.name(), documentId, Long.toString(version),
                result, current ? AiSummaryStatus.SUCCEEDED.name() : AiSummaryStatus.STALE.name());
        if (current && AiSummaryStatus.SUCCEEDED.name().equals(summary.getStatus())) {
            documentRepository.updateAiSummaryIfCurrent(documentId, version,
                    truncate(summary.getSummaryMd(), DOCUMENT_SUMMARY_MAX_CHARS));
        }
        return summary.getStatus();
    }

    private void executeCircleSummary(AsyncTask task, String circleId, String sourceVersion) {
        StudyCircle circle = circleRepository.findById(circleId).orElse(null);
        if (circle == null) {
            persistCircleSummary(task, circleId, sourceVersion, null);
            asyncTaskService.succeed(task, taskResult(AiSummaryStatus.STALE.name(),
                    AiTargetType.CIRCLE.name(), circleId, sourceVersion));
            return;
        }
        CircleSummarySnapshot snapshot = assembleCircleSummary(circle);
        if (!sourceVersion.equals(snapshot.sourceVersion())) {
            persistCircleSummary(task, circleId, sourceVersion, null);
            asyncTaskService.succeed(task, taskResult(AiSummaryStatus.STALE.name(),
                    AiTargetType.CIRCLE.name(), circleId, sourceVersion));
            return;
        }

        SummaryResult result = aiGatewayClient.summarize(AiTargetType.CIRCLE.name(), circleId,
                snapshot.title(), snapshot.content(), snapshot.items(), CIRCLE_SUMMARY_MAX_CHARS);
        requireSummary(result);
        String status = inTransaction(() -> persistCircleSummary(task, circleId, sourceVersion, result));
        asyncTaskService.succeed(task, taskResult(status, AiTargetType.CIRCLE.name(), circleId, sourceVersion));
    }

    private String persistCircleSummary(AsyncTask task, String circleId, String sourceVersion, SummaryResult result) {
        StudyCircle circle = circleRepository.findByIdForUpdate(circleId).orElse(null);
        boolean current = false;
        if (circle != null) {
            current = sourceVersion.equals(assembleCircleSummary(circle).sourceVersion());
        }
        if (current && result == null) {
            throw new IllegalStateException("AI 总结结果缺失");
        }
        return saveSummary(task, AiTargetType.CIRCLE.name(), circleId, sourceVersion, result,
                current ? AiSummaryStatus.SUCCEEDED.name() : AiSummaryStatus.STALE.name()).getStatus();
    }

    private AiSummary saveSummary(AsyncTask task, String targetType, String targetId, String sourceVersion,
                                  SummaryResult result, String status) {
        AiSummary candidate = buildSummary(task, targetType, targetId, sourceVersion, result, status);
        aiSummaryRepository.insertIgnore(candidate);
        AiSummary stored = aiSummaryRepository.findByTargetAndVersion(targetType, targetId, sourceVersion)
                .orElse(candidate);
        if (AiSummaryStatus.STALE.name().equals(stored.getStatus())) {
            candidate.setId(stored.getId());
            aiSummaryRepository.updateStaleResult(candidate);
            stored = aiSummaryRepository.findByTargetAndVersion(targetType, targetId, sourceVersion)
                    .orElse(candidate);
        }
        return stored;
    }

    private AiSummary buildSummary(AsyncTask task, String targetType, String targetId, String sourceVersion,
                                   SummaryResult result, String status) {
        AiUsage usage = result == null ? null : result.usage();
        LocalDateTime now = LocalDateTime.now();
        return AiSummary.builder()
                .id("ais-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16))
                .targetType(targetType)
                .targetId(targetId)
                .sourceVersion(sourceVersion)
                .summaryMd(result == null ? null : result.summaryMd())
                .status(status)
                .taskId(task.getId())
                .modelName(usage == null ? null : usage.model())
                .promptTokens(usage == null ? null : usage.promptTokens())
                .completionTokens(usage == null ? null : usage.completionTokens())
                .totalTokens(usage == null ? null : usage.totalTokens())
                .usageSource(usage == null ? null : usage.source())
                .latencyMs(usage == null ? null : usage.latencyMs())
                .createdAt(now)
                .updatedAt(now)
                .build();
    }

    private CircleSummarySnapshot assembleCircleSummary(StudyCircle circle) {
        List<CircleTopic> topics = new ArrayList<>(topicRepository.listByCircle(circle.getId()));
        topics.sort(Comparator.comparing(CircleTopic::getId, Comparator.nullsLast(String::compareTo)));
        List<String> topicIds = topics.stream().map(CircleTopic::getId).filter(Objects::nonNull).toList();
        List<ContentComment> comments = new ArrayList<>(
                commentRepository.listByTargets(CommentTargetType.TOPIC.getCode(), topicIds));
        comments.sort(Comparator.comparing(ContentComment::getId, Comparator.nullsLast(String::compareTo)));
        Map<String, CircleTopic> topicById = new LinkedHashMap<>();
        for (CircleTopic topic : topics) {
            topicById.put(topic.getId(), topic);
        }

        String sourceVersion = sourceVersion(circle, topics, comments);
        List<Map<String, Object>> items = new ArrayList<>();
        StringBuilder content = new StringBuilder("# ")
                .append(nullToEmpty(circle.getName())).append("\n\n")
                .append(nullToEmpty(circle.getDescription()));
        for (CircleTopic topic : topics) {
            String title = nullToEmpty(topic.getTitle());
            String topicContent = nullToEmpty(topic.getContentMd());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", "TOPIC");
            item.put("id", topic.getId());
            item.put("title", title);
            item.put("content", topicContent);
            item.put("updatedAt", topic.getUpdatedAt());
            items.add(item);
            content.append("\n\n## ").append(title).append("\n\n").append(topicContent);
        }
        for (ContentComment comment : comments) {
            CircleTopic topic = topicById.get(comment.getTargetId());
            String title = topic == null ? "圈子评论" : nullToEmpty(topic.getTitle());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", "COMMENT");
            item.put("id", comment.getId());
            item.put("topicId", comment.getTargetId());
            item.put("title", title);
            item.put("content", nullToEmpty(comment.getContent()));
            item.put("createdAt", comment.getCreatedAt());
            items.add(item);
            content.append("\n\n> ").append(nullToEmpty(comment.getContent()));
        }
        if (topics.isEmpty() && comments.isEmpty()) {
            content = new StringBuilder("圈子「").append(nullToEmpty(circle.getName()))
                    .append("」目前暂无话题或评论，请生成一段说明，指出尚未产生可总结的讨论。");
        }
        return new CircleSummarySnapshot(sourceVersion, nullToEmpty(circle.getName()), content.toString(), items);
    }

    private String sourceVersion(StudyCircle circle, List<CircleTopic> topics, List<ContentComment> comments) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateHashPart(digest, circle.getId());
            updateHashPart(digest, circle.getUpdatedAt());
            updateHashPart(digest, Integer.toString(topics.size()));
            for (CircleTopic topic : topics) {
                updateHashPart(digest, topic.getId());
                updateHashPart(digest, topic.getUpdatedAt());
                updateHashPart(digest, Boolean.toString(Boolean.TRUE.equals(topic.getIsPinned())));
                updateHashPart(digest, Boolean.toString(Boolean.TRUE.equals(topic.getIsEssence())));
            }
            updateHashPart(digest, Integer.toString(comments.size()));
            for (ContentComment comment : comments) {
                updateHashPart(digest, comment.getId());
                updateHashPart(digest, comment.getTargetId());
                updateHashPart(digest, comment.getCreatedAt());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("无法生成圈子总结来源版本", ex);
        }
    }

    private void updateHashPart(MessageDigest digest, Object value) {
        byte[] bytes = (value == null ? "null" : value.toString()).getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
        digest.update(bytes);
    }

    private boolean isCurrentPublishedDocument(StudyDocument document, Long version) {
        return document != null && Integer.valueOf(DocStatus.PUBLISHED.getCode()).equals(document.getStatus())
                && version != null && version.equals(document.getVersion());
    }

    private void requireSummary(SummaryResult result) {
        if (result == null || result.summaryMd() == null || result.summaryMd().isBlank()) {
            throw new IllegalStateException("AI 服务未返回有效总结");
        }
    }

    private Optional<AiSummary> findSummaryFromPayload(AsyncTask task) {
        JsonNode payload = parsePayload(task.getPayloadJson());
        String targetType = payload.path("targetType").asText("");
        String targetId = payload.path("targetId").asText("");
        String sourceVersion = payload.path("sourceVersion").asText("");
        if (targetType.isBlank() || targetId.isBlank() || sourceVersion.isBlank()) {
            return Optional.empty();
        }
        return aiSummaryRepository.findByTargetAndVersion(targetType, targetId, sourceVersion);
    }

    private String payloadText(AsyncTask task, String field) {
        return parsePayload(task.getPayloadJson()).path(field).asText("");
    }

    private JsonNode parsePayload(String json) {
        try {
            return objectMapper.readTree(json == null || json.isBlank() ? "{}" : json);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("AI 总结任务参数无效", ex);
        }
    }

    private AiSummaryVO toVO(AiSummary summary) {
        return AiSummaryVO.builder()
                .targetType(summary.getTargetType())
                .targetId(summary.getTargetId())
                .sourceVersion(summary.getSourceVersion())
                .summaryMd(summary.getSummaryMd())
                .status(summary.getStatus())
                .usage(toUsage(summary))
                .createdAt(summary.getCreatedAt())
                .build();
    }

    private AiUsage toUsage(AiSummary summary) {
        if (summary.getModelName() == null && summary.getPromptTokens() == null
                && summary.getCompletionTokens() == null && summary.getTotalTokens() == null
                && summary.getUsageSource() == null && summary.getLatencyMs() == null) {
            return null;
        }
        return new AiUsage(summary.getModelName(), summary.getPromptTokens(), summary.getCompletionTokens(),
                summary.getTotalTokens(), summary.getUsageSource(), summary.getLatencyMs());
    }

    private Map<String, Object> taskResult(String status, String targetType, String targetId, String sourceVersion) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", status);
        result.put("targetType", targetType);
        result.put("targetId", targetId);
        result.put("sourceVersion", sourceVersion);
        return result;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 总结任务参数序列化失败");
        }
    }

    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record CircleSummarySnapshot(String sourceVersion, String title, String content,
                                          List<Map<String, Object>> items) {
    }
}
