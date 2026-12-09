package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.AiChatMessage;
import com.studyhub.domain.model.AiChatSession;
import com.studyhub.domain.model.HotNewsAgentLog;
import com.studyhub.domain.model.HotNewsAgentPolicy;
import com.studyhub.domain.port.AiChatRepository;
import com.studyhub.domain.port.AiGatewayClient.AiUsage;
import com.studyhub.infra.mapper.AiChatMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class AiChatRepositoryImpl implements AiChatRepository {

    private final AiChatMapper aiChatMapper;

    @Override
    public List<AiChatSession> listSessionsByUser(Long userId) {
        return aiChatMapper.selectSessionsByUser(userId);
    }

    @Override
    public Optional<AiChatSession> findSessionById(String sessionId) {
        return Optional.ofNullable(aiChatMapper.selectSessionById(sessionId));
    }

    @Override
    public void insertSession(AiChatSession session) {
        aiChatMapper.insertSession(session);
    }

    @Override
    public void touchSession(String sessionId) {
        aiChatMapper.touchSession(sessionId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteSession(String sessionId, Long userId) {
        int deleted = aiChatMapper.deleteSession(sessionId, userId);
        if (deleted > 0) {
            aiChatMapper.deleteMessagesBySession(sessionId);
        }
    }

    @Override
    public List<AiChatMessage> listMessagesBySession(String sessionId) {
        return aiChatMapper.selectMessagesBySession(sessionId);
    }

    @Override
    public Optional<AiChatMessage> findMessageById(String messageId) {
        return Optional.ofNullable(aiChatMapper.selectMessageById(messageId));
    }

    @Override
    public void insertMessage(AiChatMessage message) {
        aiChatMapper.insertMessage(message);
    }

    @Override
    public void updateMessageFeedback(String messageId, int feedback) {
        aiChatMapper.updateMessageFeedback(messageId, feedback);
    }

    @Override
    public PageResult<HotNewsAgentLog> pageAgentLogs(PageQuery pageQuery) {
        int page = pageQuery.clampPage();
        int size = pageQuery.clampSize();
        long total = aiChatMapper.countAgentLogs();
        if (total == 0) {
            return PageResult.of(Collections.emptyList(), 0L, page, size);
        }
        List<HotNewsAgentLog> items = aiChatMapper.selectAgentLogs(pageQuery.getOffset(), size);
        return PageResult.of(items, total, page, size);
    }

    @Override
    public HotNewsAgentPolicy findAgentPolicy() {
        return aiChatMapper.selectAgentPolicy();
    }

    @Override
    public HotNewsAgentPolicy findAgentPolicyForUpdate() {
        return aiChatMapper.selectAgentPolicyForUpdate();
    }

    @Override
    public int updateAgentPolicy(HotNewsAgentPolicy policy) {
        return aiChatMapper.updateAgentPolicy(policy);
    }

    @Override
    public void insertAgentLog(HotNewsAgentLog log) {
        aiChatMapper.insertAgentLog(log);
    }

    @Override
    public int completeAgentLog(String id, int status, int durationMs, int fetchedRaw,
                                int publishedCount, AiUsage usage, String message) {
        return aiChatMapper.completeAgentLog(id, status, durationMs, fetchedRaw, publishedCount,
                usage == null ? null : usage.totalTokens(),
                usage == null ? null : usage.model(),
                usage == null ? null : usage.promptTokens(),
                usage == null ? null : usage.completionTokens(),
                usage == null ? null : usage.totalTokens(),
                usage == null ? null : usage.source(),
                usage == null ? null : usage.latencyMs(),
                message);
    }
}
