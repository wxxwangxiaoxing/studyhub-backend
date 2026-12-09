package com.studyhub.infra.repository;

import com.studyhub.domain.model.SysPermission;
import com.studyhub.domain.model.SysRole;
import com.studyhub.domain.port.RoleRepository;
import com.studyhub.infra.mapper.SysRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class RoleRepositoryImpl implements RoleRepository {

    private final SysRoleMapper sysRoleMapper;

    @Override
    public List<SysRole> findRolesByUserId(Long userId) {
        return sysRoleMapper.selectRolesByUserId(userId);
    }

    @Override
    public List<String> findPermCodesByUserId(Long userId) {
        return sysRoleMapper.selectPermCodesByUserId(userId);
    }

    @Override
    public Optional<SysRole> findByRoleCode(String roleCode) {
        return Optional.ofNullable(sysRoleMapper.selectByRoleCode(roleCode));
    }

    @Override
    public List<SysRole> listAllRoles() {
        return sysRoleMapper.selectAllRoles();
    }

    @Override
    public List<SysPermission> listAllPermissions() {
        return sysRoleMapper.selectAllPermissions();
    }

    @Override
    public List<Long> lockAdminUserIds() {
        return sysRoleMapper.lockAdminUserIds();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void replaceUserRoles(Long userId, List<Long> roleIds, Long assignedBy) {
        sysRoleMapper.deleteUserRoles(userId);
        for (Long roleId : roleIds) {
            sysRoleMapper.insertUserRole(userId, roleId, assignedBy);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addRoleIfAbsent(Long userId, Long roleId, Long assignedBy) {
        sysRoleMapper.insertUserRole(userId, roleId, assignedBy);
    }
}
