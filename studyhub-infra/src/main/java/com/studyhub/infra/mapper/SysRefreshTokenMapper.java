package com.studyhub.infra.mapper;

import com.studyhub.domain.model.SysRefreshToken;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

@Mapper
public interface SysRefreshTokenMapper {

    int insert(SysRefreshToken token);

    SysRefreshToken selectByTokenHash(@Param("tokenHash") String tokenHash);

    int revokeByJti(@Param("jti") String jti, @Param("revokedAt") LocalDateTime revokedAt);

    int revokeAllByUserId(@Param("userId") Long userId, @Param("revokedAt") LocalDateTime revokedAt);
}
