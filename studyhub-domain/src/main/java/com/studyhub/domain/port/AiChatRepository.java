package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.AiChatMessage;
import com.studyhub.domain.model.AiChatSession;
import com.studyhub.domain.model.HotNewsAgentLog;
import com.studyhub.domain.model.HotNewsAgentPolicy;
import com.studyhub.domain.port.AiGatewayClient.AiUsage;

import java.util.List;
import java.util.Optional;

/**
 * AI 会话、消息与智能体日志仓储接口。
 */
public interface AiChatRepository {

    List<AiChatSession> listSessionsByUser(Long userId);

    Optional<AiChatSession> findSessionById(String sessionId);

    void insertSession(AiChatSession session);

    void touchSession(String sessionId);

    void deleteSession(String sessionId, Long userId);

    List<AiChatMessage> listMessagesBySession(String sessionId);

    Optional<AiChatMessage> findMessageById(String messageId);

    void insertMessage(AiChatMessage message);

    void updateMessageFeedback(String messageId, int feedback);

    PageResult<HotNewsAgentLog> pageAgentLogs(PageQuery pageQuery);

    HotNewsAgentPolicy findAgentPolicy();

    HotNewsAgentPolicy findAgentPolicyForUpdate();

    int updateAgentPolicy(HotNewsAgentPolicy policy);

    void insertAgentLog(HotNewsAgentLog log);

    int completeAgentLog(String id, int status, int durationMs, int fetchedRaw,
                         int publishedCount, AiUsage usage, String message);
}
