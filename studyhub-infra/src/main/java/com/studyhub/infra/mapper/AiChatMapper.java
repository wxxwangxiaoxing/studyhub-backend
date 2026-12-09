package com.studyhub.infra.mapper;

import com.studyhub.domain.model.AiChatMessage;
import com.studyhub.domain.model.AiChatSession;
import com.studyhub.domain.model.HotNewsAgentLog;
import com.studyhub.domain.model.HotNewsAgentPolicy;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AiChatMapper {

    List<AiChatSession> selectSessionsByUser(@Param("userId") Long userId);

    AiChatSession selectSessionById(@Param("id") String id);

    void insertSession(AiChatSession session);

    void touchSession(@Param("id") String id);

    int deleteMessagesBySession(@Param("sessionId") String sessionId);

    int deleteSession(@Param("id") String id, @Param("userId") Long userId);

    List<AiChatMessage> selectMessagesBySession(@Param("sessionId") String sessionId);

    AiChatMessage selectMessageById(@Param("id") String id);

    void insertMessage(AiChatMessage message);

    void updateMessageFeedback(@Param("id") String id, @Param("feedback") int feedback);

    long countAgentLogs();

    List<HotNewsAgentLog> selectAgentLogs(@Param("offset") int offset, @Param("limit") int limit);

    HotNewsAgentPolicy selectAgentPolicy();

    HotNewsAgentPolicy selectAgentPolicyForUpdate();

    int updateAgentPolicy(HotNewsAgentPolicy policy);

    void insertAgentLog(HotNewsAgentLog log);

    int completeAgentLog(@Param("id") String id, @Param("status") int status,
                         @Param("durationMs") int durationMs, @Param("fetchedRaw") int fetchedRaw,
                         @Param("publishedCount") int publishedCount, @Param("tokensUsed") Integer tokensUsed,
                         @Param("modelName") String modelName, @Param("promptTokens") Integer promptTokens,
                         @Param("completionTokens") Integer completionTokens, @Param("totalTokens") Integer totalTokens,
                         @Param("usageSource") String usageSource, @Param("llmLatencyMs") Integer llmLatencyMs,
                         @Param("message") String message);
}
