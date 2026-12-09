package com.studyhub.domain.port;

import com.studyhub.domain.model.SysUser;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 用户仓储端口。
 */
public interface UserRepository {

    void updateProfile(SysUser user);

    Optional<PublicProfile> findPublicProfile(Long id);

    List<PublicProfile> listPublicConnections(Long id, boolean followers);

    record PublicProfile(Long id, String username, String displayName, String role, String avatar,
                         String title, String bio, String interestsJson, long followerCount, long followingCount) {}

    Optional<SysUser> findById(Long id);

    Optional<SysUser> findByIdForUpdate(Long id);

    List<SysUser> findByIds(Collection<Long> ids);

    Optional<SysUser> findByUsernameOrEmail(String account);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    void insert(SysUser user);

    void updateLastLogin(Long userId, LocalDateTime loginAt, String clientIp);

    void updatePassword(Long userId, String passwordHash, LocalDateTime passwordUpdatedAt);

    int updateStatusIfCurrent(Long userId, int expectedStatus, int status,
                              LocalDateTime mutedUntil, LocalDateTime updatedAt);
}
