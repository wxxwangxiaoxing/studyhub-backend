package com.studyhub.infra.mapper;

import com.studyhub.domain.model.SysPermission;
import com.studyhub.domain.model.SysRole;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SysRoleMapper {

    List<SysRole> selectRolesByUserId(@Param("userId") Long userId);

    List<String> selectPermCodesByUserId(@Param("userId") Long userId);

    SysRole selectByRoleCode(@Param("roleCode") String roleCode);

    List<SysRole> selectAllRoles();

    List<SysPermission> selectAllPermissions();

    List<Long> lockAdminUserIds();

    int deleteUserRoles(@Param("userId") Long userId);

    int insertUserRole(@Param("userId") Long userId,
                       @Param("roleId") Long roleId,
                       @Param("assignedBy") Long assignedBy);
}
