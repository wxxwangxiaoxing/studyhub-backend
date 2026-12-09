package com.studyhub.app.dto.auth;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class LoginLogVO {

    private Long id;
    private String username;
    private Integer loginType;
    private Integer status;
    private String failReason;
    private String clientIp;
    private String userAgent;
    private LocalDateTime loginAt;
}
