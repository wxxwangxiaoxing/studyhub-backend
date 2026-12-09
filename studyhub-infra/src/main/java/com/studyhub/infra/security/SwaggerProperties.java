package com.studyhub.infra.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * API 文档访问配置（绑定 studyhub.swagger.*）。
 */
@Data
@ConfigurationProperties(prefix = "studyhub.swagger")
public class SwaggerProperties {

    /**
     * 默认关闭，本地开发可通过配置显式开启。
     */
    private boolean enabled = false;
}
