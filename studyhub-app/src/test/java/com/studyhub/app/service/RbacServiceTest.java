package com.studyhub.app.service;

import com.studyhub.app.dto.auth.AssignRoleRequest;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.AdminConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.model.SysRole;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.RefreshTokenRepository;
import com.studyhub.domain.port.RoleRepository;
import com.studyhub.domain.port.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RbacServiceTest {

    @Mock private RoleRepository roleRepository;
    @Mock private UserRepository userRepository;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private AuditLogRecorder auditLogRecorder;
    private RbacService rbacService;
    private final TestAuthenticatedUser admin = new TestAuthenticatedUser(1L, "admin", "jti",
            Instant.now().plusSeconds(60), List.of(RolePolicy.ADMIN), List.of());

    @BeforeEach
    void setUp() {
        rbacService = new RbacService(roleRepository, userRepository, refreshTokenRepository, auditLogRecorder);
    }

    @Test
    void preventsSelfDemotion() {
        when(roleRepository.lockAdminUserIds()).thenReturn(List.of(1L, 2L));
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(SysUser.builder().id(1L).build()));
        when(roleRepository.findRolesByUserId(1L)).thenReturn(List.of(SysRole.builder().roleCode(RolePolicy.ADMIN).build()));
        AssignRoleRequest request = new AssignRoleRequest();
        request.setRoleCodes(List.of(RolePolicy.MEMBER));

        BizException exception = assertThrows(BizException.class,
                () -> rbacService.assignUserRoles(admin, 1L, request, "127.0.0.1"));

        assertEquals(ErrorCode.CONFLICT, exception.getErrorCode());
        verify(roleRepository, never()).replaceUserRoles(any(), any(), any());
    }

    @Test
    void preventsRemovingLastAdmin() {
        when(roleRepository.lockAdminUserIds()).thenReturn(List.of(2L));
        when(userRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(SysUser.builder().id(2L).build()));
        when(roleRepository.findRolesByUserId(2L)).thenReturn(List.of(SysRole.builder().roleCode(RolePolicy.ADMIN).build()));
        AssignRoleRequest request = new AssignRoleRequest();
        request.setRoleCodes(List.of(RolePolicy.MEMBER));

        BizException exception = assertThrows(BizException.class,
                () -> rbacService.assignUserRoles(admin, 2L, request, "127.0.0.1"));

        assertEquals(ErrorCode.CONFLICT, exception.getErrorCode());
        verify(roleRepository, never()).replaceUserRoles(any(), any(), any());
    }

    @Test
    void assignsRolesAndWritesAudit() {
        when(roleRepository.lockAdminUserIds()).thenReturn(List.of(1L));
        when(userRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(SysUser.builder().id(2L).build()));
        when(roleRepository.findRolesByUserId(2L)).thenReturn(List.of(SysRole.builder().roleCode(RolePolicy.MEMBER).build()));
        when(roleRepository.findByRoleCode(RolePolicy.AUTHOR)).thenReturn(Optional.of(SysRole.builder().id(2L).roleCode(RolePolicy.AUTHOR).build()));
        AssignRoleRequest request = new AssignRoleRequest();
        request.setRoleCodes(List.of(RolePolicy.AUTHOR));

        List<String> result = rbacService.assignUserRoles(admin, 2L, request, "127.0.0.1");

        assertEquals(List.of(RolePolicy.AUTHOR), result);
        verify(roleRepository).replaceUserRoles(2L, List.of(2L), 1L);
        verify(auditLogRecorder).record(eq(1L), eq(AdminConstants.ACTION_USER_ROLE), eq("USER:2"),
                any(), any(), any(), eq("127.0.0.1"));
    }
}
