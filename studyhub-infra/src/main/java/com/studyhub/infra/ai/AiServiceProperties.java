package com.studyhub.infra.ai;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "studyhub.ai")
public class AiServiceProperties {

    private boolean enabled;
    private String baseUrl;
    private int timeoutSeconds = 60;
    private String internalToken;
}
