package com.studyhub.app.service;

import com.studyhub.app.dto.auth.AssignRoleRequest;
import com.studyhub.app.dto.auth.PermissionVO;
import com.studyhub.app.dto.auth.RoleVO;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.constant.AdminConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.model.SysRole;
import com.studyhub.domain.port.AuditLogRepository;
import com.studyhub.domain.port.RefreshTokenRepository;
import com.studyhub.domain.port.RoleRepository;
import com.studyhub.domain.port.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * RBAC 角色与权限管理服务。
 */
@Service
@RequiredArgsConstructor
public class RbacService {

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditLogRecorder auditLogRecorder;

    public List<RoleVO> listRoles() {
        return roleRepository.listAllRoles().stream()
                .map(r -> RoleVO.builder().id(r.getId()).roleCode(r.getRoleCode()).roleName(r.getRoleName())
                        .description(r.getDescription()).isSystem(r.getIsSystem()).status(r.getStatus()).build())
                .toList();
    }

    public List<PermissionVO> listPermissions() {
        return roleRepository.listAllPermissions().stream()
                .map(p -> PermissionVO.builder().id(p.getId()).permCode(p.getPermCode()).permName(p.getPermName())
                        .module(p.getModule()).description(p.getDescription()).build())
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public List<String> assignUserRoles(AuthenticatedUser admin, Long targetUserId,
                                        AssignRoleRequest request, String clientIp) {
        List<Long> adminUserIds = roleRepository.lockAdminUserIds();
        userRepository.findByIdForUpdate(targetUserId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "目标用户不存在"));

        List<String> currentRoles = roleRepository.findRolesByUserId(targetUserId).stream()
                .map(SysRole::getRoleCode).toList();
        List<String> nextRoles = request.getRoleCodes().stream()
                .filter(code -> code != null && !code.isBlank())
                .map(code -> code.trim().toUpperCase())
                .distinct()
                .toList();
        if (nextRoles.isEmpty() || nextRoles.stream().anyMatch("GUEST"::equals)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "角色编码无效");
        }
        boolean removingAdmin = currentRoles.contains("ADMIN") && !nextRoles.contains("ADMIN");
        if (admin.getUserId().equals(targetUserId) && removingAdmin) {
            throw new BizException(ErrorCode.CONFLICT, "不能移除当前管理员自己的管理员角色");
        }
        if (removingAdmin && adminUserIds.contains(targetUserId) && adminUserIds.size() <= 1) {
            throw new BizException(ErrorCode.CONFLICT, "系统必须至少保留一名有效管理员");
        }
        List<SysRole> roles = nextRoles.stream()
                .map(code -> roleRepository.findByRoleCode(code)
                        .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "未知角色编码: " + code)))
                .toList();
        List<String> validatedRoles = roles.stream().map(SysRole::getRoleCode).toList();

        roleRepository.replaceUserRoles(targetUserId, roles.stream().map(SysRole::getId).toList(), admin.getUserId());
        refreshTokenRepository.revokeAllByUserId(targetUserId, LocalDateTime.now());
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_USER_ROLE, "USER:" + targetUserId,
                currentRoles, validatedRoles, null, clientIp);
        return validatedRoles;
    }
}
