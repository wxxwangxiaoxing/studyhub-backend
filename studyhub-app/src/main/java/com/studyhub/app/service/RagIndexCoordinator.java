package com.studyhub.app.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.domain.model.AsyncTask;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.common.constant.RequestIdConstants;
import com.studyhub.domain.port.AiGatewayClient;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.RagIndexRepository;
import com.studyhub.domain.port.RagIndexRepository.RagTask;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
@RequiredArgsConstructor
public class RagIndexCoordinator {

    private static final int MAX_RETRIES = 10;

    private final RagIndexRepository repository;
    private final AiGatewayClient gateway;
    private final AsyncTaskService asyncTaskService;
    private final DocumentRepository documentRepository;
    private final ObjectMapper objectMapper;
    private final MeterRegistry meterRegistry;

    @Scheduled(fixedDelayString = "${studyhub.ai.index-poll-ms:3000}")
    public void processPending() {
        // 索引维护与召回开关解耦，确保下架和删除任务在 AI 关闭时仍能清理向量。
        for (RagTask task : repository.claimDue(10)) {
            String previousRequestId = MDC.get(RequestIdConstants.MDC_KEY);
            if (!RequestIdConstants.isValid(previousRequestId)) {
                MDC.put(RequestIdConstants.MDC_KEY, "rag-" + task.claimToken());
            }
            try {
                synchronize(task);
            } catch (RuntimeException ex) {
                log.warn("RAG 后台同步失败，文档 {} 版本 {}：{}", task.documentId(), task.revision(), ex.getMessage());
            } finally {
                if (previousRequestId == null) {
                    MDC.remove(RequestIdConstants.MDC_KEY);
                } else {
                    MDC.put(RequestIdConstants.MDC_KEY, previousRequestId);
                }
            }
        }
    }

    public void reindexDocument(String documentId) {
        repository.enqueue(documentId);
    }

    public void enqueueReindex(String documentId) {
        repository.enqueue(documentId);
    }

    public void executeReindex(AsyncTask job) {
        String documentId = readDocumentId(job.getPayloadJson());
        StudyDocument document = documentRepository.findById(documentId)
                .orElseThrow(() -> new IllegalStateException("文档不存在或已被删除"));
        repository.enqueue(documentId);
        RagTask task = repository.claimDocument(documentId).orElse(null);
        if (task == null) {
            long revision = document.getVersion() == null ? 1L : document.getVersion();
            if (!repository.isSynced(documentId, revision)) {
                throw new IllegalStateException("RAG 任务正由其他实例处理，请稍后重试");
            }
        } else {
            synchronize(task);
        }
        asyncTaskService.updateProgress(job, 100);
        asyncTaskService.succeed(job, Map.of(
                "documentId", documentId,
                "revision", task == null ? document.getVersion() : task.revision()));
    }

    public void executeRebuild(AsyncTask job) {
        List<String> documentIds = new ArrayList<>();
        String cursor = "";
        while (true) {
            List<String> ids = repository.allKnownDocumentIds(cursor, 50);
            if (ids.isEmpty()) {
                break;
            }
            documentIds.addAll(ids);
            cursor = ids.get(ids.size() - 1);
        }

        int processed = 0;
        for (String documentId : documentIds) {
            StudyDocument document = documentRepository.findById(documentId).orElse(null);
            if (document == null) {
                // 已删除文档由删除同步任务清理，不参与全量重建。
                continue;
            }
            repository.enqueue(documentId);
            RagTask task = repository.claimDocument(documentId).orElse(null);
            if (task == null) {
                long revision = document.getVersion() == null ? 1L : document.getVersion();
                if (!repository.isSynced(documentId, revision)) {
                    throw new IllegalStateException("RAG 任务正由其他实例处理，请稍后重试");
                }
            } else {
                synchronize(task);
            }
            processed++;
            asyncTaskService.updateProgress(job, (int) (processed * 95L / Math.max(1, documentIds.size())));
        }
        asyncTaskService.updateProgress(job, 100);
        asyncTaskService.succeed(job, Map.of(
                "indexedCount", processed,
                "documentCount", documentIds.size()));
    }

    private String readDocumentId(String payloadJson) {
        try {
            JsonNode payload = payloadJson == null || payloadJson.isBlank()
                    ? objectMapper.createObjectNode() : objectMapper.readTree(payloadJson);
            String documentId = payload.path("documentId").asText("").trim();
            if (documentId.isEmpty()) {
                throw new IllegalArgumentException("documentId 为空");
            }
            return documentId;
        } catch (Exception ex) {
            throw new IllegalStateException("RAG 重索引任务参数无效", ex);
        }
    }

    private boolean synchronize(RagTask task) {
        String previousRequestId = MDC.get(RequestIdConstants.MDC_KEY);
        if (!RequestIdConstants.isValid(previousRequestId)) {
            MDC.put(RequestIdConstants.MDC_KEY, "rag-" + task.claimToken());
        }
        Timer.Sample sample = Timer.start(meterRegistry);
        String outcome = "failure";
        String operation = task.published() ? "sync" : "delete";
        try {
            gateway.syncRag(task);
            if (task.published()) {
                boolean marked = repository.markSynced(task.documentId(), task.revision(), task.claimToken());
                recordSyncCounter("success", operation);
                outcome = "success";
                return marked;
            }
            boolean deleted = repository.markDeleted(task.documentId(), task.revision(), task.claimToken());
            recordSyncCounter("success", operation);
            outcome = "success";
            return deleted;
        } catch (RuntimeException ex) {
            recordSyncCounter("failure", operation);
            int baseDelay = Math.min(300, 5 << Math.min(6, task.retries()));
            int delay = Math.max(1, (int) (baseDelay * (0.8 + ThreadLocalRandom.current().nextDouble() * 0.4)));
            String error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            repository.postpone(task.documentId(), task.revision(), task.claimToken(), delay, error);
            if (task.retries() + 1 >= MAX_RETRIES) {
                Counter.builder("studyhub.rag.sync.dead_letter.total")
                        .description("RAG 同步进入死信状态的数量")
                        .tag("operation", operation)
                        .register(meterRegistry)
                        .increment();
                log.error("RAG 同步进入死信状态，文档 {} 版本 {}，请人工检查：{}",
                        task.documentId(), task.revision(), error);
            } else {
                log.warn("RAG 同步失败，文档 {} 版本 {} 将在 {} 秒后重试：{}",
                        task.documentId(), task.revision(), delay, error);
            }
            throw new IllegalStateException("RAG 同步失败：" + error, ex);
        } finally {
            sample.stop(Timer.builder("studyhub.rag.sync.duration")
                    .description("RAG 单次同步耗时")
                    .tags("outcome", outcome, "operation", operation)
                    .register(meterRegistry));
            if (previousRequestId == null) {
                MDC.remove(RequestIdConstants.MDC_KEY);
            } else {
                MDC.put(RequestIdConstants.MDC_KEY, previousRequestId);
            }
        }
    }

    private void recordSyncCounter(String outcome, String operation) {
        Counter.builder("studyhub.rag.sync.total")
                .description("RAG 同步结果数量")
                .tags("outcome", outcome, "operation", operation)
                .register(meterRegistry)
                .increment();
    }
}
