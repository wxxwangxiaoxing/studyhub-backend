package com.studyhub.infra.repository;

import com.studyhub.domain.model.SysRefreshToken;
import com.studyhub.domain.port.RefreshTokenRepository;
import com.studyhub.infra.mapper.SysRefreshTokenMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class RefreshTokenRepositoryImpl implements RefreshTokenRepository {

    private final SysRefreshTokenMapper sysRefreshTokenMapper;

    @Override
    public void insert(SysRefreshToken token) {
        sysRefreshTokenMapper.insert(token);
    }

    @Override
    public Optional<SysRefreshToken> findByTokenHash(String tokenHash) {
        return Optional.ofNullable(sysRefreshTokenMapper.selectByTokenHash(tokenHash));
    }

    @Override
    public int revokeByJti(String jti, LocalDateTime revokedAt) {
        return sysRefreshTokenMapper.revokeByJti(jti, revokedAt);
    }

    @Override
    public void revokeAllByUserId(Long userId, LocalDateTime revokedAt) {
        sysRefreshTokenMapper.revokeAllByUserId(userId, revokedAt);
    }
}
