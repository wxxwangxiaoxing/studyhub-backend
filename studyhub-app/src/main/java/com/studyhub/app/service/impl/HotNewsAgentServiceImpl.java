package com.studyhub.app.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.admin.AgentPolicyVO;
import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.admin.SaveAgentPolicyRequest;
import com.studyhub.app.service.AsyncTaskService;
import com.studyhub.app.service.AuditLogRecorder;
import com.studyhub.app.service.HotNewsAgentService;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.constant.AdminConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.AsyncTaskStatus;
import com.studyhub.domain.enums.AsyncTaskType;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class HotNewsAgentServiceImpl implements HotNewsAgentService {

    private final AiChatRepository aiChatRepository;
    private final PortalRepository portalRepository;
    private final AuditLogRecorder auditLogRecorder;
    private final AsyncTaskService asyncTaskService;
    private final AiGatewayClient aiGatewayClient;
    private final ObjectMapper objectMapper;

    @Override
    public AgentPolicyVO getPolicy() {
        HotNewsAgentPolicy policy = aiChatRepository.findAgentPolicy();
        return policy == null ? toVO(defaultPolicy()) : toVO(policy);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AgentPolicyVO updatePolicy(AuthenticatedUser admin, SaveAgentPolicyRequest request, String clientIp) {
        HotNewsAgentPolicy policy = aiChatRepository.findAgentPolicyForUpdate();
        if (policy == null) throw new BizException(ErrorCode.INTERNAL_ERROR, "智能体策略配置缺失");
        Map<String, Object> before = state(policy);
        policy.setModelName(request.getModelName().trim());
        policy.setMaxBatchItems(request.getMaxBatchItems());
        policy.setAutoTranslateZh(request.getAutoTranslateZh());
        policy.setAutoCirclePrompt(request.getAutoCirclePrompt());
        policy.setBlockedKeywords(request.getBlockedKeywords() == null ? "" : request.getBlockedKeywords().trim());
        policy.setUpdatedBy(admin.getUserId());
        policy.setUpdatedAt(LocalDateTime.now());
        if (aiChatRepository.updateAgentPolicy(policy) == 0) {
            throw new BizException(ErrorCode.CONFLICT, "智能体策略配置已变更，请刷新后重试");
        }
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_AGENT_POLICY, "AGENT_POLICY:HOT_NEWS",
                before, state(policy), null, clientIp);
        return toVO(policy);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AsyncTaskAcceptedVO startRun(AuthenticatedUser admin, String clientIp, String idempotencyKey) {
        return enqueueRun(admin.getUserId(), 1, List.of(), idempotencyKey, clientIp);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AsyncTaskAcceptedVO startAutomaticRun(List<String> sourceKeys, String idempotencyKey) {
        return enqueueRun(0L, 0, sourceKeys, idempotencyKey, "");
    }

    private AsyncTaskAcceptedVO enqueueRun(Long operatorId, int triggeredBy, List<String> sourceKeys,
                                           String idempotencyKey, String clientIp) {
        AsyncTask task;
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("clientIp", clientIp == null ? "" : clientIp);
            payload.put("triggeredBy", triggeredBy);
            payload.put("sourceKeys", sourceKeys);
            task = asyncTaskService.create(AsyncTaskType.HOT_NEWS_AGENT.name(), operatorId,
                    idempotencyKey, objectMapper.writeValueAsString(payload), 3);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "智能体任务参数序列化失败");
        }
        if (AsyncTaskStatus.PENDING.name().equals(task.getStatus())) {
            HotNewsAgentLog log = HotNewsAgentLog.builder().id(task.getId()).triggeredBy(triggeredBy)
                    .startedAt(LocalDateTime.now()).durationMs(0).fetchedRaw(0).publishedCount(0)
                    .status(3).message("运行中").build();
            aiChatRepository.insertAgentLog(log);
            auditLogRecorder.record(operatorId, AdminConstants.ACTION_AGENT_RUN, "AGENT_RUN:" + task.getId(),
                    null, Map.of("status", "QUEUED", "triggeredBy", triggeredBy == 1 ? "MANUAL" : "CRON",
                            "sourceKeys", sourceKeys), null, clientIp);
        }
        return AsyncTaskAcceptedVO.of(task.getId());
    }

    @Override
    public void executeTask(AsyncTask task) {
        JsonNode payload;
        try {
            payload = objectMapper.readTree(task.getPayloadJson() == null ? "{}" : task.getPayloadJson());
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("智能体任务参数无效", ex);
        }
        List<String> sourceKeys = new ArrayList<>();
        payload.path("sourceKeys").forEach(node -> {
            if (!node.asText().isBlank()) sourceKeys.add(node.asText());
        });
        String clientIp = payload.path("clientIp").asText("");
        int triggeredBy = payload.path("triggeredBy").asInt(1);
        executeRun(task.getId(), task.getCreatedBy(), triggeredBy, sourceKeys, clientIp, task);
    }

    private void executeRun(String runId, Long operatorId, int triggeredBy, List<String> requestedKeys,
                            String clientIp, AsyncTask asyncTask) {
        long started = System.nanoTime();
        List<HotNewsSource> selected = List.of();
        int fetchedRaw = 0;
        int published = 0;
        int blocked = 0;
        Map<String, String> sourceErrors = new LinkedHashMap<>();
        AiUsage usage = null;
        try {
            selected = selectSources(requestedKeys);
            if (selected.isEmpty()) {
                finishSuccess(runId, operatorId, triggeredBy, clientIp, asyncTask, started, 0,
                        0, 0, 0, "无启用的热榜数据源，跳过抓取", null);
                return;
            }
            HotNewsAgentPolicy policy = aiChatRepository.findAgentPolicy();
            if (policy == null) policy = defaultPolicy();
            List<String> keywords = Arrays.stream(policy.getBlockedKeywords().split("[,，\\n]"))
                    .map(String::trim).filter(keyword -> !keyword.isEmpty())
                    .map(keyword -> keyword.toLowerCase(Locale.ROOT)).toList();
            List<Map<String, Object>> requests = selected.stream().map(source -> Map.<String, Object>of(
                    "sourceKey", source.getSourceKey(),
                    "sourceLabel", source.getName(),
                    "sourceType", source.getSourceType(),
                    "sourceUrl", source.getSourceUrl(),
                    "maxItems", source.getMaxItems() == null ? 20 : source.getMaxItems()
            )).toList();
            HotNewsCollectionResult result = aiGatewayClient.collectHotNews(requests, keywords,
                    Boolean.TRUE.equals(policy.getAutoTranslateZh()) ? policy.getMaxBatchItems() : 0);
            usage = result.usage();
            if (result.errors() != null) {
                List<String> selectedKeys = selected.stream().map(HotNewsSource::getSourceKey).toList();
                for (Map.Entry<String, String> error : result.errors().entrySet()) {
                    if (selectedKeys.contains(error.getKey())) {
                        sourceErrors.put(error.getKey(), error.getValue());
                    }
                }
            }
            Map<String, List<HotNewsCandidate>> candidatesBySource = new LinkedHashMap<>();
            selected.forEach(source -> candidatesBySource.put(source.getSourceKey(), new ArrayList<>()));
            for (HotNewsCandidate candidate : result.items()) {
                List<HotNewsCandidate> candidates = candidatesBySource.get(candidate.sourceKey());
                if (candidates != null) candidates.add(candidate);
            }
            for (HotNewsSource source : selected) {
                List<HotNewsCandidate> candidates = candidatesBySource.get(source.getSourceKey());
                fetchedRaw += candidates.size();
                try {
                    for (HotNewsCandidate candidate : candidates) {
                        if (isBlocked(candidate, keywords)) {
                            blocked++;
                            continue;
                        }
                        HotNewsItem item = toItem(candidate, runId);
                        if (item == null) continue;
                        portalRepository.upsertHotNews(item);
                        published++;
                    }
                } catch (RuntimeException ex) {
                    log.warn("热榜源落库失败，sourceKey={}, runId={}", source.getSourceKey(), runId, ex);
                    sourceErrors.put(source.getSourceKey(), "部分热榜条目落库失败");
                }
            }

            // 新候选在落库前过滤；站内旧数据继续执行既有人工 moderation 语义。
            int limit = Math.max(25, Math.min(200, policy.getMaxBatchItems() * 4));
            List<HotNewsItem> existing = portalRepository.listHotNewsForAgent(limit);
            for (HotNewsItem item : existing) {
                if (Boolean.TRUE.equals(item.getIsBlocked())) continue;
                String text = (item.getTitle() + " " + item.getAiSummary()).toLowerCase(Locale.ROOT);
                if (keywords.stream().anyMatch(text::contains)) {
                    blocked += portalRepository.blockHotNewsIfCurrent(item.getId(), false);
                }
            }

            LocalDateTime syncedAt = LocalDateTime.now();
            for (HotNewsSource source : selected) {
                String error = sourceErrors.get(source.getSourceKey());
                int updated = portalRepository.updateHotNewsSourceStatus(source.getSourceKey(), syncedAt,
                        error == null ? 0 : 2, error);
                if (updated == 0) throw new IllegalStateException("热榜数据源状态更新失败：" + source.getSourceKey());
            }
            int status = sourceErrors.isEmpty() ? 0 : (sourceErrors.size() == selected.size() ? 2 : 1);
            String message = "已完成外部热榜抓取，候选 " + fetchedRaw + " 条，入库 " + published
                    + " 条，屏蔽 " + blocked + " 条" + (sourceErrors.isEmpty() ? "" : "，失败源 " + sourceErrors.size() + " 个");
            finishSuccess(runId, operatorId, triggeredBy, clientIp, asyncTask, started, status,
                    fetchedRaw, published, blocked, message, usage);
        } catch (RuntimeException ex) {
            log.warn("热榜智能体运行失败，runId={}", runId, ex);
            LocalDateTime syncedAt = LocalDateTime.now();
            for (HotNewsSource source : selected) {
                try {
                    portalRepository.updateHotNewsSourceStatus(source.getSourceKey(), syncedAt, 2,
                            "热榜抓取任务失败");
                } catch (RuntimeException statusEx) {
                    log.warn("热榜数据源失败状态写入失败，sourceKey={}, runId={}", source.getSourceKey(), runId);
                }
            }
            int duration = (int) ((System.nanoTime() - started) / 1_000_000);
            String detail = ex.getMessage() == null ? "未知错误" : ex.getMessage();
            String message = "智能体运行失败：" + detail;
            aiChatRepository.completeAgentLog(runId, 2, duration, fetchedRaw, published, usage,
                    message.length() > 500 ? message.substring(0, 500) : message);
            asyncTaskService.fail(asyncTask, "HOT_NEWS_AGENT_FAILED", message);
            auditLogRecorder.record(operatorId, AdminConstants.ACTION_AGENT_RUN, "AGENT_RUN:" + runId,
                    Map.of("status", "RUNNING"), Map.of("status", "FAILED"), message, clientIp);
        }
    }

    private void finishSuccess(String runId, Long operatorId, int triggeredBy, String clientIp,
                               AsyncTask asyncTask, long started, int status, int fetchedRaw,
                               int published, int blocked, String message, AiUsage usage) {
        int duration = (int) ((System.nanoTime() - started) / 1_000_000);
        aiChatRepository.completeAgentLog(runId, status, duration, fetchedRaw, published, usage, message);
        if (status == 2) {
            asyncTaskService.fail(asyncTask, "HOT_NEWS_AGENT_FAILED", message);
        } else {
            asyncTaskService.succeed(asyncTask, Map.of("fetchedRaw", fetchedRaw,
                    "publishedCount", published, "blocked", blocked, "status", status, "message", message));
        }
        auditLogRecorder.record(operatorId, AdminConstants.ACTION_AGENT_RUN, "AGENT_RUN:" + runId,
                Map.of("status", "RUNNING"), Map.of("status", status == 2 ? "FAILED" : status == 1 ? "PARTIAL" : "SUCCESS",
                        "triggeredBy", triggeredBy == 1 ? "MANUAL" : "CRON", "fetchedRaw", fetchedRaw,
                        "publishedCount", published, "blocked", blocked), message, clientIp);
    }

    private List<HotNewsSource> selectSources(List<String> requestedKeys) {
        List<HotNewsSource> enabled = portalRepository.listHotNewsSources().stream()
                .filter(source -> Boolean.TRUE.equals(source.getEnabled())).toList();
        if (requestedKeys == null || requestedKeys.isEmpty()) return enabled;
        return enabled.stream().filter(source -> requestedKeys.contains(source.getSourceKey())).toList();
    }

    private boolean isBlocked(HotNewsCandidate candidate, List<String> keywords) {
        String text = (candidate.title() + " " + candidate.summary() + " " + candidate.tag()).toLowerCase(Locale.ROOT);
        return keywords.stream().anyMatch(text::contains);
    }

    private HotNewsItem toItem(HotNewsCandidate candidate, String batchId) {
        String title = truncate(candidate.title(), 255);
        String url = truncate(candidate.url(), 500);
        if (title.isBlank() || url.isBlank()) return null;
        try {
            URI uri = URI.create(url);
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null) return null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
        LocalDateTime publishedAt = LocalDateTime.now();
        if (candidate.publishedAt() != null && !candidate.publishedAt().isBlank()) {
            try {
                publishedAt = LocalDateTime.ofInstant(Instant.parse(candidate.publishedAt()), ZoneOffset.UTC);
            } catch (RuntimeException ex) {
                log.debug("热榜候选时间无效，使用当前时间，runId={}", batchId);
            }
        }
        return HotNewsItem.builder().id("news-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16))
                .sourceKey(truncate(candidate.sourceKey(), 64)).sourceLabel(truncate(candidate.sourceLabel(), 64))
                .title(title).aiSummary(truncate(candidate.summary(), 4000)).tag(truncate(candidate.tag(), 64))
                .heatText(truncate(candidate.heat(), 64)).url(url).urlHash(url.toLowerCase(Locale.ROOT))
                .isPinned(false).isBlocked(false).batchId(batchId).publishedAt(publishedAt).build();
    }

    private String truncate(String value, int maxLength) {
        if (value == null) return "";
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private HotNewsAgentPolicy defaultPolicy() {
        return HotNewsAgentPolicy.builder().id(1L).modelName("gemini-2.5-flash").maxBatchItems(25)
                .autoTranslateZh(true).autoCirclePrompt(true).blockedKeywords("培训班, 包过, 刷单, 代考").build();
    }

    private Map<String, Object> state(HotNewsAgentPolicy policy) {
        return Map.of("modelName", policy.getModelName(), "maxBatchItems", policy.getMaxBatchItems(),
                "autoTranslateZh", policy.getAutoTranslateZh(), "autoCirclePrompt", policy.getAutoCirclePrompt(),
                "blockedKeywords", policy.getBlockedKeywords());
    }

    private AgentPolicyVO toVO(HotNewsAgentPolicy policy) {
        return AgentPolicyVO.builder().modelName(policy.getModelName()).maxBatchItems(policy.getMaxBatchItems())
                .autoTranslateZh(policy.getAutoTranslateZh()).autoCirclePrompt(policy.getAutoCirclePrompt())
                .blockedKeywords(policy.getBlockedKeywords()).updatedAt(policy.getUpdatedAt()).build();
    }
}
