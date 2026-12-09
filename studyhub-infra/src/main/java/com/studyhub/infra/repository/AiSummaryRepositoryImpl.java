package com.studyhub.infra.repository;

import com.studyhub.domain.model.AiSummary;
import com.studyhub.domain.port.AiSummaryRepository;
import com.studyhub.infra.mapper.AiSummaryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class AiSummaryRepositoryImpl implements AiSummaryRepository {

    private final AiSummaryMapper aiSummaryMapper;

    @Override
    public int insertIgnore(AiSummary summary) {
        return aiSummaryMapper.insertIgnore(summary);
    }

    @Override
    public int updateStaleResult(AiSummary summary) {
        return aiSummaryMapper.updateStaleResult(summary);
    }

    @Override
    public Optional<AiSummary> findByTargetAndVersion(String targetType, String targetId, String sourceVersion) {
        return Optional.ofNullable(aiSummaryMapper.selectByTargetAndVersion(targetType, targetId, sourceVersion));
    }

    @Override
    public Optional<AiSummary> findByTaskId(String taskId) {
        return Optional.ofNullable(aiSummaryMapper.selectByTaskId(taskId));
    }

    @Override
    public Optional<AiSummary> findLatestSucceeded(String targetType, String targetId) {
        return Optional.ofNullable(aiSummaryMapper.selectLatestSucceeded(targetType, targetId));
    }
}
