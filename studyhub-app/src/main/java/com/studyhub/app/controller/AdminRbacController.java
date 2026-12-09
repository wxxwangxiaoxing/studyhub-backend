package com.studyhub.app.controller;

import com.studyhub.app.dto.auth.AssignRoleRequest;
import com.studyhub.app.dto.auth.PermissionVO;
import com.studyhub.app.dto.auth.RoleVO;
import com.studyhub.app.service.RbacService;
import com.studyhub.common.api.Result;
import com.studyhub.app.util.HttpServletRequestUtils;
import com.studyhub.common.auth.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import com.studyhub.common.auth.RolePolicy;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * RBAC 角色与权限管理接口（管理员专用）。
 */
@RestController
@RequestMapping("/api/v1/admin/rbac")
@PreAuthorize(RolePolicy.HAS_ADMIN)
@RequiredArgsConstructor
public class AdminRbacController {

    private final RbacService rbacService;

    @GetMapping("/roles")
    public Result<List<RoleVO>> listRoles() {
        return Result.ok(rbacService.listRoles());
    }

    @GetMapping("/permissions")
    public Result<List<PermissionVO>> listPermissions() {
        return Result.ok(rbacService.listPermissions());
    }

    @PutMapping("/users/{userId}/roles")
    public Result<List<String>> assignUserRoles(@AuthenticationPrincipal AuthenticatedUser admin,
                                                @PathVariable Long userId,
                                                @Valid @RequestBody AssignRoleRequest request,
                                                HttpServletRequest httpRequest) {
        return Result.ok(rbacService.assignUserRoles(admin, userId, request,
                HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }
}
