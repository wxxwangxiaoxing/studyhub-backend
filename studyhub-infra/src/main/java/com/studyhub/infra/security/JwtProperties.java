package com.studyhub.infra.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * JWT 双 Token 配置属性（绑定 studyhub.jwt.*）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "studyhub.jwt")
public class JwtProperties {

    private String secret;
    private long accessExpirationSeconds = 900;
    private long refreshExpirationSeconds = 604800;
}
