package com.studyhub.app.service;

import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.domain.model.HotNewsSource;
import com.studyhub.domain.port.PortalRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotNewsCollectionSchedulerTest {

    @Mock private PortalRepository portalRepository;
    @Mock private HotNewsAgentService hotNewsAgentService;

    @Test
    void onlyDueEnabledSourcesAreQueuedWithStableIdempotencyKey() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime dueSync = now.minusMinutes(16).withSecond(0).withNano(0);
        when(portalRepository.listHotNewsSources()).thenReturn(List.of(
                source("GITHUB", true, null, 20),
                source("HN", true, dueSync, 15),
                source("CN", true, now.minusMinutes(10), 30),
                source("OFF", false, null, 5)));
        when(hotNewsAgentService.startAutomaticRun(anyList(), anyString())).thenReturn(AsyncTaskAcceptedVO.of("job"));
        HotNewsCollectionScheduler scheduler = new HotNewsCollectionScheduler(portalRepository, hotNewsAgentService);

        scheduler.enqueueDueSources();
        scheduler.enqueueDueSources();

        // 同一上次同步时间产生相同幂等键，重复检查由 async_task 唯一键去重。
        verify(hotNewsAgentService, times(2)).startAutomaticRun(List.of("GITHUB"), "hot-news:auto:GITHUB:never");
        verify(hotNewsAgentService, times(2)).startAutomaticRun(List.of("HN"),
                "hot-news:auto:HN:" + dueSync.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmm")));
        verify(hotNewsAgentService, never()).startAutomaticRun(eqSourceKeys("CN"), anyString());
        verify(hotNewsAgentService, never()).startAutomaticRun(eqSourceKeys("OFF"), anyString());
    }

    @Test
    void oneEnqueueFailureDoesNotPreventOtherSources() {
        when(portalRepository.listHotNewsSources()).thenReturn(List.of(
                source("GITHUB", true, null, 20), source("HN", true, null, 15)));
        doThrow(new IllegalStateException("queue unavailable")).when(hotNewsAgentService)
                .startAutomaticRun(List.of("GITHUB"), "hot-news:auto:GITHUB:never");

        new HotNewsCollectionScheduler(portalRepository, hotNewsAgentService).enqueueDueSources();

        verify(hotNewsAgentService).startAutomaticRun(List.of("HN"), "hot-news:auto:HN:never");
    }

    private HotNewsSource source(String key, boolean enabled, LocalDateTime lastSync, int interval) {
        return HotNewsSource.builder().sourceKey(key).enabled(enabled).lastSyncAt(lastSync)
                .intervalMinutes(interval).build();
    }

    private List<String> eqSourceKeys(String key) {
        return org.mockito.ArgumentMatchers.eq(List.of(key));
    }
}
