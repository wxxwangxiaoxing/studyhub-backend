package com.studyhub.app.service;

import com.studyhub.domain.model.HotNewsSource;
import com.studyhub.domain.port.PortalRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 单实例每分钟检查到期源，按源创建系统 async_task；数据库幂等键避免并发/重启重复执行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HotNewsCollectionScheduler {

    private static final DateTimeFormatter SYNC_KEY_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmm");
    private final PortalRepository portalRepository;
    private final HotNewsAgentService hotNewsAgentService;

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void enqueueDueSources() {
        LocalDateTime now = LocalDateTime.now();
        for (HotNewsSource source : portalRepository.listHotNewsSources()) {
            if (!Boolean.TRUE.equals(source.getEnabled())) continue;
            int interval = source.getIntervalMinutes() == null ? 30 : Math.max(1, source.getIntervalMinutes());
            if (source.getLastSyncAt() != null && now.isBefore(source.getLastSyncAt().plusMinutes(interval))) continue;
            String syncMarker = source.getLastSyncAt() == null ? "never" : source.getLastSyncAt().format(SYNC_KEY_TIME);
            String idempotencyKey = "hot-news:auto:" + source.getSourceKey() + ":" + syncMarker;
            try {
                hotNewsAgentService.startAutomaticRun(List.of(source.getSourceKey()), idempotencyKey);
            } catch (RuntimeException ex) {
                // 单源入队失败不影响其他到期源；不记录可能含敏感信息的任务 payload。
                log.warn("热榜自动任务入队失败，sourceKey={}", source.getSourceKey(), ex);
            }
        }
    }
}
