package com.studyhub.app.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.admin.AsyncTaskVO;
import com.studyhub.app.service.AsyncTaskService;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.AsyncTaskStatus;
import com.studyhub.domain.model.AsyncTask;
import com.studyhub.domain.port.AsyncTaskRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AsyncTaskServiceImpl implements AsyncTaskService {

    private static final int LEASE_SECONDS = 7200;
    private static final int MAX_ERROR_LENGTH = 1000;

    private final AsyncTaskRepository repository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AsyncTask create(String type, Long createdBy, String idempotencyKey,
                            String payloadJson, int maxAttempts) {
        if (type == null || type.isBlank() || createdBy == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "异步任务类型和操作人不能为空");
        }
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        Optional<AsyncTask> existing = repository.findByCreatorTypeAndIdempotencyKey(createdBy, type, normalizedKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        AsyncTask task = AsyncTask.builder()
                .id("job-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20))
                .type(type)
                .status(AsyncTaskStatus.PENDING.name())
                .progress(0)
                .attempt(0)
                .maxAttempts(Math.max(1, maxAttempts))
                .payloadJson(validateJson(payloadJson))
                .idempotencyKey(normalizedKey)
                .createdBy(createdBy)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        repository.insertIgnore(task);
        Optional<AsyncTask> stored = repository.findById(task.getId());
        if (stored.isEmpty() && normalizedKey != null) {
            stored = repository.findByCreatorTypeAndIdempotencyKey(createdBy, type, normalizedKey);
        }
        return stored.orElseThrow(() -> new BizException(ErrorCode.INTERNAL_ERROR, "异步任务创建失败"));
    }

    @Override
    public Optional<AsyncTask> findById(String jobId) {
        return repository.findById(jobId);
    }

    @Override
    public AsyncTaskVO getTask(String jobId) {
        AsyncTask task = repository.findById(jobId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "异步任务不存在"));
        return toVO(task);
    }

    @Override
    public List<AsyncTask> claimDue(int limit) {
        List<AsyncTask> claimed = new ArrayList<>();
        for (String id : repository.selectDueIds(Math.max(1, limit))) {
            String token = UUID.randomUUID().toString().replace("-", "");
            if (repository.claim(id, token, LEASE_SECONDS) == 1) {
                repository.findClaimed(id, token).ifPresent(claimed::add);
            }
        }
        return claimed;
    }

    @Override
    public void updateProgress(AsyncTask task, int progress) {
        int safeProgress = Math.max(0, Math.min(100, progress));
        repository.updateProgress(task.getId(), task.getClaimToken(), safeProgress);
    }

    @Override
    public void succeed(AsyncTask task, Object result) {
        String resultJson = serializeResult(result);
        if (repository.succeed(task.getId(), task.getClaimToken(), resultJson) == 0) {
            log.warn("异步任务状态更新失败，可能已过期或被接管：{}", task.getId());
        }
    }

    @Override
    public void fail(AsyncTask task, String errorCode, String errorMessage) {
        int delay = Math.min(300, 5 << Math.min(6, Math.max(0, task.getAttempt() - 1)));
        repository.fail(task.getId(), task.getClaimToken(), delay,
                truncate(errorCode, 64), truncate(errorMessage, MAX_ERROR_LENGTH));
    }

    private AsyncTaskVO toVO(AsyncTask task) {
        return new AsyncTaskVO(
                task.getId(), task.getType(), task.getStatus(), task.getProgress(),
                task.getAttempt(), task.getMaxAttempts(), task.getNextAttemptAt(),
                task.getStartedAt(), task.getFinishedAt(), task.getErrorCode(),
                task.getErrorMessage(), parseResult(task.getResultJson()), task.getCreatedBy(),
                task.getCreatedAt(), task.getUpdatedAt());
    }

    private JsonNode parseResult(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception ex) {
            log.warn("异步任务 result_json 无法解析，taskId 由调用方记录", ex);
            return null;
        }
    }

    private String validateJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            objectMapper.readTree(json);
            return json;
        } catch (Exception ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "异步任务 payload_json 不是合法 JSON");
        }
    }

    private String serializeResult(Object result) {
        if (result == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(result);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "异步任务结果序列化失败");
        }
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String normalized = key.trim();
        if (normalized.length() > 128) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Idempotency-Key 长度不能超过 128");
        }
        return normalized;
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
