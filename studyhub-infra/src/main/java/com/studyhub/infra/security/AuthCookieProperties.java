package com.studyhub.infra.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 认证 Cookie 配置（绑定 studyhub.auth.*）。
 */
@Data
@ConfigurationProperties(prefix = "studyhub.auth")
public class AuthCookieProperties {

    /**
     * Refresh Cookie 默认仅通过 HTTPS 发送。
     */
    private boolean cookieSecure = true;
}
