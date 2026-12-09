package com.studyhub.app.service;

import com.studyhub.common.constant.CircleConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.UserRepository;

/**
 * 用户发言资格校验。
 */
public final class SpeakingPolicy {

    private SpeakingPolicy() {
    }

    public static SysUser requireAllowed(UserRepository userRepository, Long userId) {
        SysUser user = userRepository.findById(userId)
                .orElseThrow(() -> new BizException(ErrorCode.UNAUTHORIZED, "用户不存在"));
        if (Integer.valueOf(UserStatus.MUTED.getCode()).equals(user.getStatus())
                && (user.getMutedUntil() == null || user.getMutedUntil().isAfter(java.time.LocalDateTime.now()))) {
            throw new BizException(ErrorCode.FORBIDDEN, CircleConstants.MSG_USER_MUTED);
        }
        return user;
    }
}
