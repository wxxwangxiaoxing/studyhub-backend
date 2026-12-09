package com.studyhub.app.controller;

import com.studyhub.app.dto.admin.AgentPolicyVO;
import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.admin.AsyncTaskVO;
import com.studyhub.app.dto.admin.SaveAgentPolicyRequest;
import com.studyhub.app.dto.ai.HotNewsAgentLogVO;
import com.studyhub.app.service.AiService;
import com.studyhub.app.service.AsyncTaskService;
import com.studyhub.app.service.HotNewsAgentService;
import com.studyhub.app.util.HttpServletRequestUtils;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/ai")
@PreAuthorize(RolePolicy.HAS_ADMIN)
@RequiredArgsConstructor
public class AdminAiAgentController {

    private final AiService aiService;
    private final AsyncTaskService asyncTaskService;
    private final HotNewsAgentService hotNewsAgentService;

    @GetMapping("/agent-logs")
    public Result<PageResult<HotNewsAgentLogVO>> listAgentLogs(PageQuery pageQuery) {
        return Result.ok(aiService.listAgentLogs(pageQuery));
    }

    @PostMapping("/documents/{docId}/reindex")
    public ResponseEntity<Result<AsyncTaskAcceptedVO>> reindexDocument(
            @AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String docId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        AsyncTaskAcceptedVO accepted = aiService.reindexDocument(admin, docId,
                HttpServletRequestUtils.resolveClientIp(httpRequest), idempotencyKey);
        return ResponseEntity.accepted().body(Result.ok(accepted));
    }

    @PostMapping("/rag/rebuild")
    public ResponseEntity<Result<AsyncTaskAcceptedVO>> rebuildAllRagIndexes(
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        return ResponseEntity.accepted().body(Result.ok(aiService.rebuildAllRagIndexes(admin,
                HttpServletRequestUtils.resolveClientIp(httpRequest), idempotencyKey)));
    }

    @GetMapping("/tasks/{jobId}")
    public Result<AsyncTaskVO> getTask(@PathVariable String jobId) {
        return Result.ok(asyncTaskService.getTask(jobId));
    }

    @GetMapping("/agent-policy")
    public Result<AgentPolicyVO> getAgentPolicy() {
        return Result.ok(hotNewsAgentService.getPolicy());
    }

    @PutMapping("/agent-policy")
    public Result<AgentPolicyVO> updateAgentPolicy(@AuthenticationPrincipal AuthenticatedUser admin,
                                                   @Valid @RequestBody SaveAgentPolicyRequest request,
                                                   HttpServletRequest httpRequest) {
        return Result.ok(hotNewsAgentService.updatePolicy(admin, request,
                HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @PostMapping("/agent-runs")
    public ResponseEntity<Result<AsyncTaskAcceptedVO>> startAgentRun(
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Result.ok(hotNewsAgentService.startRun(
                admin, HttpServletRequestUtils.resolveClientIp(httpRequest), idempotencyKey)));
    }
}
