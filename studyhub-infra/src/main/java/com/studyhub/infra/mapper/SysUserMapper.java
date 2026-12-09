package com.studyhub.infra.mapper;

import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.UserRepository.PublicProfile;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface SysUserMapper {

    int updateProfile(SysUser user);

    PublicProfile selectPublicProfile(@Param("id") Long id);

    List<PublicProfile> selectPublicConnections(@Param("id") Long id, @Param("followers") boolean followers);

    SysUser selectById(@Param("id") Long id);

    SysUser selectByIdForUpdate(@Param("id") Long id);

    List<SysUser> selectByIds(@Param("ids") Collection<Long> ids);

    SysUser selectByUsernameOrEmail(@Param("account") String account);

    int countByUsername(@Param("username") String username);

    int countByEmail(@Param("email") String email);

    int insert(SysUser user);

    int updateLastLogin(@Param("userId") Long userId,
                        @Param("loginAt") LocalDateTime loginAt,
                        @Param("clientIp") String clientIp);

    int updatePassword(@Param("userId") Long userId,
                       @Param("passwordHash") String passwordHash,
                       @Param("passwordUpdatedAt") LocalDateTime passwordUpdatedAt);

    int updateStatusIfCurrent(@Param("userId") Long userId,
                              @Param("expectedStatus") int expectedStatus,
                              @Param("status") int status,
                              @Param("mutedUntil") LocalDateTime mutedUntil,
                              @Param("updatedAt") LocalDateTime updatedAt);
}
