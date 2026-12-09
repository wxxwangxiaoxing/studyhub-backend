package com.studyhub.app.controller;

import com.studyhub.app.dto.growth.CreatorApplicationVO;
import com.studyhub.app.dto.growth.ReviewCreatorApplicationRequest;
import com.studyhub.app.service.CreatorApplicationService;
import com.studyhub.common.api.Result;
import com.studyhub.app.util.HttpServletRequestUtils;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端认证创作者申请审批接口（管理员专用）。
 */
@RestController
@RequestMapping("/api/v1/admin/creator-applications")
@PreAuthorize(RolePolicy.HAS_ADMIN)
@RequiredArgsConstructor
public class AdminCreatorController {

    private final CreatorApplicationService creatorApplicationService;

    @GetMapping
    public Result<List<CreatorApplicationVO>> listApplications(@RequestParam(required = false, defaultValue = "ALL") String status) {
        return Result.ok(creatorApplicationService.listApplications(status));
    }

    @PostMapping("/{applicationId}/review")
    public Result<CreatorApplicationVO> reviewApplication(@AuthenticationPrincipal AuthenticatedUser admin,
                                                          @PathVariable Long applicationId,
                                                          @Valid @RequestBody ReviewCreatorApplicationRequest request,
                                                          HttpServletRequest httpRequest) {
        return Result.ok(creatorApplicationService.reviewApplication(admin, applicationId, request,
                HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }
}
