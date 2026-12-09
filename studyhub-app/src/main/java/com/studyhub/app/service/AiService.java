package com.studyhub.app.service;

import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.ai.AiChatMessageVO;
import com.studyhub.app.dto.ai.AiChatSessionVO;
import com.studyhub.app.dto.ai.ChatRequest;
import com.studyhub.app.dto.ai.CreateSessionRequest;
import com.studyhub.app.dto.ai.OrganizeDocumentVO;
import com.studyhub.app.dto.ai.SpeedReadRequest;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.app.dto.ai.HotNewsAgentLogVO;
import com.studyhub.common.auth.AuthenticatedUser;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * AI 助手会话、流式代理与文档智能整理服务接口。
 */
public interface AiService {

    List<AiChatSessionVO> listSessions(Long userId);

    AiChatSessionVO createSession(Long userId, CreateSessionRequest request);

    List<AiChatMessageVO> listMessages(Long userId, String sessionId);

    void deleteSession(Long userId, String sessionId);

    SseEmitter streamChat(Long userId, String sessionId, ChatRequest request);

    void updateFeedback(Long userId, String messageId, int feedback);

    SseEmitter streamSpeedRead(SpeedReadRequest request);

    OrganizeDocumentVO organizeDocument(MultipartFile file);

    PageResult<HotNewsAgentLogVO> listAgentLogs(PageQuery pageQuery);

    AsyncTaskAcceptedVO reindexDocument(AuthenticatedUser admin, String docId, String clientIp,
                                        String idempotencyKey);

    AsyncTaskAcceptedVO rebuildAllRagIndexes(AuthenticatedUser admin, String clientIp,
                                            String idempotencyKey);
}
