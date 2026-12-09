package com.studyhub.domain.port;

import com.studyhub.domain.model.SysPermission;
import com.studyhub.domain.model.SysRole;

import java.util.List;
import java.util.Optional;

/**
 * RBAC 角色与权限仓储端口。
 */
public interface RoleRepository {

    List<SysRole> findRolesByUserId(Long userId);

    List<String> findPermCodesByUserId(Long userId);

    Optional<SysRole> findByRoleCode(String roleCode);

    List<SysRole> listAllRoles();

    List<SysPermission> listAllPermissions();

    List<Long> lockAdminUserIds();

    void replaceUserRoles(Long userId, List<Long> roleIds, Long assignedBy);

    void addRoleIfAbsent(Long userId, Long roleId, Long assignedBy);
}
