package com.studyhub.app.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.event.NotificationCreatedEvent;
import com.studyhub.domain.event.NotificationStateChangedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PreDestroy;

/**
 * 单实例通知 SSE 连接中心。领域事件只会在事务提交后到达这里。
 */
@Slf4j
@Component
public class NotificationSseHub {

    static final long HEARTBEAT_INTERVAL_SECONDS = 15L;
    static final int MAX_CONNECTIONS_PER_USER = 5;
    private static final long SSE_TIMEOUT_MS = 60L * 60L * 1000L;

    private final ObjectMapper objectMapper;
    private final ScheduledExecutorService heartbeatScheduler;
    private final Map<Long, Set<SseEmitter>> connections = new ConcurrentHashMap<>();
    private final Map<SseEmitter, ScheduledFuture<?>> heartbeats = new ConcurrentHashMap<>();

    @Autowired
    public NotificationSseHub(ObjectMapper objectMapper) {
        this(objectMapper, Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "notification-sse-heartbeat");
            thread.setDaemon(true);
            return thread;
        }));
    }

    NotificationSseHub(ObjectMapper objectMapper, ScheduledExecutorService heartbeatScheduler) {
        this.objectMapper = objectMapper;
        this.heartbeatScheduler = heartbeatScheduler;
    }

    public SseEmitter connect(Long userId, long unreadCount) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        connections.compute(userId, (id, existing) -> {
            Set<SseEmitter> userConnections = existing == null
                    ? ConcurrentHashMap.newKeySet()
                    : existing;
            if (userConnections.size() >= MAX_CONNECTIONS_PER_USER) {
                throw new BizException(ErrorCode.TOO_MANY_REQUESTS, "通知实时连接数已达上限");
            }
            userConnections.add(emitter);
            return userConnections;
        });

        Runnable cleanup = () -> cleanup(userId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(error -> {
            log.debug("通知 SSE 连接异常，userId={}", userId, error);
            cleanup.run();
        });

        ScheduledFuture<?> heartbeat = heartbeatScheduler.scheduleAtFixedRate(
                () -> sendHeartbeat(userId, emitter),
                HEARTBEAT_INTERVAL_SECONDS,
                HEARTBEAT_INTERVAL_SECONDS,
                TimeUnit.SECONDS);
        heartbeats.put(emitter, heartbeat);

        try {
            sendEvent(emitter, "connected", Map.of("userId", userId));
            sendEvent(emitter, "unread-count", Map.of("unreadCount", unreadCount));
        } catch (IOException | RuntimeException ex) {
            cleanup.run();
            try {
                emitter.completeWithError(ex);
            } catch (RuntimeException ignored) {
                // 连接可能已断开，无需重复处理。
            }
            throw ex instanceof RuntimeException runtime
                    ? runtime
                    : new IllegalStateException("通知 SSE 连接初始化失败", ex);
        }
        return emitter;
    }

    @EventListener
    public void onNotificationCreated(NotificationCreatedEvent event) {
        sendToUser(event.recipientId(), "notification-created", Map.of(
                "id", event.notificationId(),
                "unreadCount", event.unreadCount()
        ));
    }

    @EventListener
    public void onNotificationStateChanged(NotificationStateChangedEvent event) {
        sendToUser(event.recipientId(), "notification-state", Map.of(
                "unreadCount", event.unreadCount()
        ));
    }

    int getConnectionCount(Long userId) {
        Set<SseEmitter> userConnections = connections.get(userId);
        return userConnections == null ? 0 : userConnections.size();
    }

    private void sendHeartbeat(Long userId, SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().comment("heartbeat"));
        } catch (IOException | RuntimeException ex) {
            cleanup(userId, emitter);
        }
    }

    private void sendToUser(Long userId, String eventName, Map<String, Object> payload) {
        Set<SseEmitter> userConnections = connections.get(userId);
        if (userConnections == null || userConnections.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : List.copyOf(userConnections)) {
            try {
                sendEvent(emitter, eventName, payload);
            } catch (IOException | RuntimeException ex) {
                cleanup(userId, emitter);
            }
        }
    }

    private void sendEvent(SseEmitter emitter, String eventName, Map<String, Object> payload) throws IOException {
        String json = objectMapper.writeValueAsString(payload);
        emitter.send(SseEmitter.event()
                .name(eventName)
                .data(json, MediaType.APPLICATION_JSON));
    }

    private void cleanup(Long userId, SseEmitter emitter) {
        ScheduledFuture<?> heartbeat = heartbeats.remove(emitter);
        if (heartbeat != null) {
            heartbeat.cancel(false);
        }
        connections.computeIfPresent(userId, (id, userConnections) -> {
            userConnections.remove(emitter);
            return userConnections.isEmpty() ? null : userConnections;
        });
    }

    @PreDestroy
    public void shutdown() {
        heartbeatScheduler.shutdownNow();
        connections.values().forEach(userConnections -> userConnections.forEach(SseEmitter::complete));
        connections.clear();
        heartbeats.clear();
    }
}
