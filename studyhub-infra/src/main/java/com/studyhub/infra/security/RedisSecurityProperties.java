package com.studyhub.infra.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Redis 安全故障策略（绑定 studyhub.redis.*）。
 */
@Data
@ConfigurationProperties(prefix = "studyhub.redis")
public class RedisSecurityProperties {

    /**
     * 默认失败关闭；仅开发环境显式开启后，Redis 故障才降级放行。
     */
    private boolean failOpen = false;
}
