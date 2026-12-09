package com.studyhub.app.controller;

import com.studyhub.app.dto.admin.AdminCircleQuery;
import com.studyhub.app.dto.admin.AdminCircleVO;
import com.studyhub.app.dto.admin.AdminDocumentQuery;
import com.studyhub.app.dto.admin.AdminDocumentVO;
import com.studyhub.app.dto.admin.AdminUserQuery;
import com.studyhub.app.dto.admin.AdminUserVO;
import com.studyhub.app.dto.admin.DashboardVO;
import com.studyhub.app.dto.admin.UpdateAdminCircleRequest;
import com.studyhub.app.dto.admin.UpdateDocumentStatusRequest;
import com.studyhub.app.dto.admin.UpdateUserStatusRequest;
import com.studyhub.app.dto.circle.CircleJoinRequestVO;
import com.studyhub.app.dto.circle.CreateCircleRequest;
import com.studyhub.app.dto.circle.ReviewJoinRequest;
import com.studyhub.app.service.AdminService;
import com.studyhub.app.util.HttpServletRequestUtils;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize(RolePolicy.HAS_ADMIN)
@RequiredArgsConstructor
public class AdminManagementController {

    private final AdminService adminService;

    @GetMapping("/dashboard")
    public Result<DashboardVO> dashboard() {
        return Result.ok(adminService.dashboard());
    }

    @GetMapping("/users")
    public Result<PageResult<AdminUserVO>> listUsers(AdminUserQuery query) {
        return Result.ok(adminService.listUsers(query));
    }

    @PatchMapping("/users/{id}/status")
    public Result<AdminUserVO> updateUserStatus(@AuthenticationPrincipal AuthenticatedUser admin,
                                                @PathVariable Long id,
                                                @Valid @RequestBody UpdateUserStatusRequest request,
                                                HttpServletRequest httpRequest) {
        return Result.ok(adminService.updateUserStatus(admin, id, request,
                HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @GetMapping("/documents")
    public Result<PageResult<AdminDocumentVO>> listDocuments(AdminDocumentQuery query) {
        return Result.ok(adminService.listDocuments(query));
    }

    @PatchMapping("/documents/{id}/status")
    public Result<AdminDocumentVO> updateDocumentStatus(@AuthenticationPrincipal AuthenticatedUser admin,
                                                        @PathVariable String id,
                                                        @Valid @RequestBody UpdateDocumentStatusRequest request,
                                                        HttpServletRequest httpRequest) {
        return Result.ok(adminService.updateDocumentStatus(admin, id, request,
                HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @GetMapping("/circles")
    public Result<PageResult<AdminCircleVO>> listCircles(AdminCircleQuery query) {
        return Result.ok(adminService.listCircles(query));
    }

    @PostMapping("/circles")
    public Result<AdminCircleVO> createCircle(@AuthenticationPrincipal AuthenticatedUser admin,
                                              @Valid @RequestBody CreateCircleRequest request,
                                              HttpServletRequest httpRequest) {
        return Result.ok(adminService.createCircle(admin, request, HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @PatchMapping("/circles/{id}")
    public Result<AdminCircleVO> updateCircle(@AuthenticationPrincipal AuthenticatedUser admin,
                                              @PathVariable String id,
                                              @Valid @RequestBody UpdateAdminCircleRequest request,
                                              HttpServletRequest httpRequest) {
        return Result.ok(adminService.updateCircle(admin, id, request, HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @PostMapping("/circles/{circleId}/join-requests/{requestId}/review")
    public Result<CircleJoinRequestVO> reviewJoinRequest(@AuthenticationPrincipal AuthenticatedUser admin,
                                                         @PathVariable String circleId,
                                                         @PathVariable String requestId,
                                                         @Valid @RequestBody ReviewJoinRequest request,
                                                         HttpServletRequest httpRequest) {
        return Result.ok(adminService.reviewJoinRequest(admin, circleId, requestId, request,
                HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }
}
