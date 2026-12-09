package com.studyhub.infra.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 接口限流配置（绑定 studyhub.rate-limit.*）。
 */
@Data
@ConfigurationProperties(prefix = "studyhub.rate-limit")
public class RateLimitProperties {

    private boolean enabled = true;
    private Auth auth = new Auth();
    private Ai ai = new Ai();

    @Data
    public static class Auth {
        private int loginLimit = 10;
        private int registerLimit = 5;
        private int refreshLimit = 30;
        private int windowSeconds = 60;
    }

    @Data
    public static class Ai {
        private int limit = 20;
        private int windowSeconds = 60;
    }
}
