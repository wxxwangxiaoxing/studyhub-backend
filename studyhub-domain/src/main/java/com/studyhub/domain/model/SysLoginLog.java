package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 用户登录审计日志领域模型（对应 sys_login_log）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SysLoginLog {

    private Long id;
    private Long userId;
    private String username;
    private Integer loginType;
    private Integer status;
    private String failReason;
    private String clientIp;
    private String userAgent;
    private LocalDateTime loginAt;
}
