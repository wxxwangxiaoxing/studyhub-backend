package com.studyhub.app.config;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class AsyncConfigTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void allExecutorsPropagateMdcAndExposePoolMetrics() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AsyncConfig config = new AsyncConfig(new MdcTaskDecorator(), registry);
        Map<String, Executor> executors = new LinkedHashMap<>();
        executors.put("domainEventExecutor", config.domainEventExecutor());
        executors.put("agentRunExecutor", config.agentRunExecutor());
        executors.put("aiStreamExecutor", config.aiStreamExecutor());

        for (Map.Entry<String, Executor> entry : executors.entrySet()) {
            ThreadPoolTaskExecutor executor = (ThreadPoolTaskExecutor) entry.getValue();
            executor.initialize();
            try {
                MDC.put("requestId", "req-" + entry.getKey());
                assertEquals("req-" + entry.getKey(),
                        executor.submit(() -> MDC.get("requestId")).get(5, TimeUnit.SECONDS));

                MDC.clear();
                assertNull(executor.submit(() -> MDC.get("requestId")).get(5, TimeUnit.SECONDS));
                assertNotNull(registry.find("studyhub.executor.active").tag("executor", entry.getKey()).gauge());
                assertNotNull(registry.find("studyhub.executor.queue").tag("executor", entry.getKey()).gauge());
                assertNotNull(registry.find("studyhub.executor.rejected").tag("executor", entry.getKey()).counter());
            } finally {
                executor.shutdown();
            }
        }
        registry.close();
    }
}
