package com.studyhub.infra.repository;

import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.infra.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class UserRepositoryImpl implements UserRepository {

    private final SysUserMapper sysUserMapper;

    @Override
    public void updateProfile(SysUser user) {
        sysUserMapper.updateProfile(user);
    }

    @Override
    public Optional<PublicProfile> findPublicProfile(Long id) {
        return Optional.ofNullable(sysUserMapper.selectPublicProfile(id));
    }

    @Override
    public List<PublicProfile> listPublicConnections(Long id, boolean followers) {
        return sysUserMapper.selectPublicConnections(id, followers);
    }

    @Override
    public Optional<SysUser> findById(Long id) {
        return Optional.ofNullable(sysUserMapper.selectById(id));
    }

    @Override
    public Optional<SysUser> findByIdForUpdate(Long id) {
        return Optional.ofNullable(sysUserMapper.selectByIdForUpdate(id));
    }

    @Override
    public List<SysUser> findByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        return sysUserMapper.selectByIds(ids);
    }

    @Override
    public Optional<SysUser> findByUsernameOrEmail(String account) {
        return Optional.ofNullable(sysUserMapper.selectByUsernameOrEmail(account));
    }

    @Override
    public boolean existsByUsername(String username) {
        return sysUserMapper.countByUsername(username) > 0;
    }

    @Override
    public boolean existsByEmail(String email) {
        return sysUserMapper.countByEmail(email) > 0;
    }

    @Override
    public void insert(SysUser user) {
        sysUserMapper.insert(user);
    }

    @Override
    public void updateLastLogin(Long userId, LocalDateTime loginAt, String clientIp) {
        sysUserMapper.updateLastLogin(userId, loginAt, clientIp);
    }

    @Override
    public void updatePassword(Long userId, String passwordHash, LocalDateTime passwordUpdatedAt) {
        sysUserMapper.updatePassword(userId, passwordHash, passwordUpdatedAt);
    }

    @Override
    public int updateStatusIfCurrent(Long userId, int expectedStatus, int status,
                                     LocalDateTime mutedUntil, LocalDateTime updatedAt) {
        return sysUserMapper.updateStatusIfCurrent(userId, expectedStatus, status, mutedUntil, updatedAt);
    }
}
