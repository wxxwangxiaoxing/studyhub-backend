package com.studyhub.app.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 应用异步执行器配置。
 */
@Configuration
public class AsyncConfig {

    private final MdcTaskDecorator mdcTaskDecorator;
    private final MeterRegistry meterRegistry;

    public AsyncConfig(MdcTaskDecorator mdcTaskDecorator, MeterRegistry meterRegistry) {
        this.mdcTaskDecorator = mdcTaskDecorator;
        this.meterRegistry = meterRegistry;
    }

    @Bean("domainEventExecutor")
    public Executor domainEventExecutor() {
        return executor("domainEventExecutor", 2, 4, 200, "domain-event-", 10);
    }

    @Bean("agentRunExecutor")
    public Executor agentRunExecutor() {
        return executor("agentRunExecutor", 1, 2, 32, "agent-run-", 30);
    }

    @Bean("aiStreamExecutor")
    public Executor aiStreamExecutor() {
        return executor("aiStreamExecutor", 4, 16, 64, "ai-stream-", 30);
    }

    private Executor executor(String name, int corePoolSize, int maxPoolSize, int queueCapacity,
                              String threadNamePrefix, int awaitTerminationSeconds) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(threadNamePrefix);
        executor.setTaskDecorator(mdcTaskDecorator);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(awaitTerminationSeconds);

        Counter rejected = Counter.builder("studyhub.executor.rejected")
                .description("异步执行器拒绝任务数")
                .tag("executor", name)
                .register(meterRegistry);
        ThreadPoolExecutor.CallerRunsPolicy callerRunsPolicy = new ThreadPoolExecutor.CallerRunsPolicy();
        executor.setRejectedExecutionHandler((task, rejectedExecutor) -> {
            rejected.increment();
            callerRunsPolicy.rejectedExecution(task, rejectedExecutor);
        });

        Gauge.builder("studyhub.executor.active", executor, ThreadPoolTaskExecutor::getActiveCount)
                .description("异步执行器活跃线程数")
                .tag("executor", name)
                .register(meterRegistry);
        Gauge.builder("studyhub.executor.queue", executor,
                        value -> {
                            ThreadPoolExecutor pool = value.getThreadPoolExecutor();
                            return pool == null ? 0 : pool.getQueue().size();
                        })
                .description("异步执行器排队任务数")
                .tag("executor", name)
                .register(meterRegistry);
        return executor;
    }
}
