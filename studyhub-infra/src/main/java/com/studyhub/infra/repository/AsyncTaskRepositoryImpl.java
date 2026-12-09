package com.studyhub.infra.repository;

import com.studyhub.domain.model.AsyncTask;
import com.studyhub.domain.port.AsyncTaskRepository;
import com.studyhub.infra.mapper.AsyncTaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class AsyncTaskRepositoryImpl implements AsyncTaskRepository {

    private final AsyncTaskMapper mapper;

    @Override
    public int insertIgnore(AsyncTask task) {
        return mapper.insertIgnore(task);
    }

    @Override
    public Optional<AsyncTask> findById(String id) {
        return Optional.ofNullable(mapper.selectById(id));
    }

    @Override
    public Optional<AsyncTask> findByCreatorTypeAndIdempotencyKey(Long createdBy, String type, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectByCreatorTypeAndIdempotencyKey(createdBy, type, idempotencyKey));
    }

    @Override
    public List<String> selectDueIds(int limit) {
        return mapper.selectDueIds(limit);
    }

    @Override
    public int claim(String id, String claimToken, int leaseSeconds) {
        return mapper.claim(id, claimToken, leaseSeconds);
    }

    @Override
    public Optional<AsyncTask> findClaimed(String id, String claimToken) {
        return Optional.ofNullable(mapper.selectClaimed(id, claimToken));
    }

    @Override
    public int updateProgress(String id, String claimToken, int progress) {
        return mapper.updateProgress(id, claimToken, progress);
    }

    @Override
    public int succeed(String id, String claimToken, String resultJson) {
        return mapper.succeed(id, claimToken, resultJson);
    }

    @Override
    public int fail(String id, String claimToken, int retryDelaySeconds,
                    String errorCode, String errorMessage) {
        return mapper.fail(id, claimToken, retryDelaySeconds, errorCode, errorMessage);
    }

    @Override
    public Map<String, Integer> countByStatus() {
        Map<String, Integer> counts = new HashMap<>();
        for (Map<String, Object> row : mapper.countByStatus()) {
            String status = stringValue(row, "status");
            Object countValue = rowValue(row, "task_count");
            if (status != null && countValue instanceof Number number) {
                counts.put(status.toUpperCase(Locale.ROOT), number.intValue());
            }
        }
        return counts;
    }

    private static String stringValue(Map<String, Object> row, String key) {
        Object value = rowValue(row, key);
        return value == null ? null : value.toString();
    }

    private static Object rowValue(Map<String, Object> row, String key) {
        Object value = row.get(key);
        if (value != null) {
            return value;
        }
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
