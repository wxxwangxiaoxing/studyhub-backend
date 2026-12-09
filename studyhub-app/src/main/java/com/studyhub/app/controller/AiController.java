package com.studyhub.app.controller;

import com.studyhub.app.dto.ai.AiChatMessageVO;
import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.ai.AiChatSessionVO;
import com.studyhub.app.dto.ai.AiSummaryJobVO;
import com.studyhub.app.dto.ai.AiSummaryVO;
import com.studyhub.app.dto.ai.ChatRequest;
import com.studyhub.app.dto.ai.CreateSessionRequest;
import com.studyhub.app.dto.ai.CreateAiSummaryRequest;
import com.studyhub.app.dto.ai.FeedbackRequest;
import com.studyhub.app.dto.ai.OrganizeDocumentVO;
import com.studyhub.app.dto.ai.SpeedReadRequest;
import com.studyhub.app.service.AiService;
import com.studyhub.app.service.AiSummaryService;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * AI 助手网关与 SSE 流式代理接口（后端核心计算由 studyhub-ai Python FastAPI 服务承担）。
 */
@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiService aiService;
    private final AiSummaryService aiSummaryService;

    @GetMapping("/sessions")
    public Result<List<AiChatSessionVO>> listSessions(@AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(aiService.listSessions(principal.getUserId()));
    }

    @PostMapping("/sessions")
    public Result<AiChatSessionVO> createSession(@AuthenticationPrincipal AuthenticatedUser principal,
                                                 @Valid @RequestBody(required = false) CreateSessionRequest request) {
        return Result.ok(aiService.createSession(principal.getUserId(),
                request == null ? new CreateSessionRequest() : request));
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public Result<List<AiChatMessageVO>> listMessages(@AuthenticationPrincipal AuthenticatedUser principal,
                                                      @PathVariable String sessionId) {
        return Result.ok(aiService.listMessages(principal.getUserId(), sessionId));
    }

    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> deleteSession(@AuthenticationPrincipal AuthenticatedUser principal,
                                      @PathVariable String sessionId) {
        aiService.deleteSession(principal.getUserId(), sessionId);
        return Result.ok();
    }

    @PostMapping(value = "/sessions/{sessionId}/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@AuthenticationPrincipal AuthenticatedUser principal,
                           @PathVariable String sessionId,
                           @Valid @RequestBody ChatRequest request) {
        return aiService.streamChat(principal.getUserId(), sessionId, request);
    }

    @PatchMapping("/messages/{messageId}/feedback")
    public Result<Void> feedback(@AuthenticationPrincipal AuthenticatedUser principal,
                                 @PathVariable String messageId,
                                 @Valid @RequestBody FeedbackRequest request) {
        aiService.updateFeedback(principal.getUserId(), messageId, request.getFeedback());
        return Result.ok();
    }

    @PostMapping(value = "/speed-read", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter speedRead(@Valid @RequestBody SpeedReadRequest request) {
        return aiService.streamSpeedRead(request);
    }

    @PostMapping(value = "/organize-document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(RolePolicy.HAS_AUTHOR_OR_ADMIN)
    public Result<OrganizeDocumentVO> organizeDocument(@RequestPart("file") MultipartFile file) {
        return Result.ok(aiService.organizeDocument(file));
    }

    @PostMapping("/summaries")
    public ResponseEntity<Result<AsyncTaskAcceptedVO>> createSummary(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CreateAiSummaryRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        AsyncTaskAcceptedVO accepted = aiSummaryService.createSummary(principal, request.getTargetType(),
                request.getTargetId(), idempotencyKey);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Result.ok(accepted));
    }

    @GetMapping("/summaries/{jobId}")
    public Result<AiSummaryJobVO> getSummary(@AuthenticationPrincipal AuthenticatedUser principal,
                                            @PathVariable String jobId) {
        return Result.ok(aiSummaryService.getSummaryJob(principal, jobId));
    }

    @GetMapping("/circles/{circleId}/summary")
    public Result<AiSummaryVO> getLatestCircleSummary(@AuthenticationPrincipal AuthenticatedUser principal,
                                                      @PathVariable String circleId) {
        return Result.ok(aiSummaryService.getLatestCircleSummary(principal, circleId));
    }
}
