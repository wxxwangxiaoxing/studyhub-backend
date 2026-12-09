package com.studyhub.app.config;

import com.studyhub.domain.enums.AsyncTaskStatus;
import com.studyhub.domain.port.AsyncTaskRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 异步任务状态与积压指标；定期刷新，避免 Prometheus 抓包时直接压测数据库。
 */
@Slf4j
@Component
public class AsyncTaskMetrics {

    private final AsyncTaskRepository repository;
    private final MeterRegistry meterRegistry;
    private final Map<AsyncTaskStatus, AtomicInteger> counts = new EnumMap<>(AsyncTaskStatus.class);

    public AsyncTaskMetrics(AsyncTaskRepository repository, MeterRegistry meterRegistry) {
        this.repository = repository;
        this.meterRegistry = meterRegistry;
        for (AsyncTaskStatus status : AsyncTaskStatus.values()) {
            AtomicInteger count = new AtomicInteger();
            counts.put(status, count);
            Gauge.builder("studyhub.async.tasks", count, AtomicInteger::get)
                    .description("异步任务状态数量")
                    .tag("status", status.name())
                    .register(meterRegistry);
        }
        Gauge.builder("studyhub.async.backlog", this, value -> value.backlog())
                .description("异步任务积压数量（PENDING + RUNNING）")
                .register(meterRegistry);
    }

    @Scheduled(fixedDelay = 10_000)
    public void refreshScheduled() {
        refresh();
    }

    public void refresh() {
        try {
            Map<String, Integer> snapshot = repository.countByStatus();
            for (AsyncTaskStatus status : AsyncTaskStatus.values()) {
                counts.get(status).set(snapshot.getOrDefault(status.name(), 0));
            }
        } catch (RuntimeException ex) {
            log.warn("异步任务指标刷新失败：{}", ex.getMessage());
        }
    }

    private int backlog() {
        return counts.get(AsyncTaskStatus.PENDING).get() + counts.get(AsyncTaskStatus.RUNNING).get();
    }
}
