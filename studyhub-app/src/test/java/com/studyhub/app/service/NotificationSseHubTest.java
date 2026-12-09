package com.studyhub.app.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.event.NotificationCreatedEvent;
import com.studyhub.domain.event.NotificationStateChangedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class NotificationSseHubTest {

    @Mock
    private ScheduledExecutorService heartbeatScheduler;
    @Mock
    private ScheduledFuture<?> heartbeatFuture;

    private NotificationSseHub hub;

    @BeforeEach
    void setUp() throws Exception {
        hub = new NotificationSseHub(new ObjectMapper(), heartbeatScheduler);
    }

    @AfterEach
    void tearDown() throws Exception {
        hub.shutdown();
    }

    @Test
    void pushesCreatedAndStateEventsOnlyToRecipientConnections() throws Exception {
        stubHeartbeat();
        try (MockedConstruction<SseEmitter> ignored = mockConstruction(SseEmitter.class)) {
            SseEmitter recipientEmitter = hub.connect(101L, 2L);
            SseEmitter otherEmitter = hub.connect(102L, 0L);
            clearInvocations(recipientEmitter, otherEmitter);

            hub.onNotificationCreated(new NotificationCreatedEvent("ntf-1", 101L, 3L));
            hub.onNotificationStateChanged(new NotificationStateChangedEvent(101L, 2L));

            verify(recipientEmitter, times(2)).send(any(SseEmitter.SseEventBuilder.class));
            verify(otherEmitter, never()).send(any(SseEmitter.SseEventBuilder.class));
        }
    }

    @Test
    void completionCallbackRemovesConnectionAndCancelsHeartbeat() throws Exception {
        stubHeartbeat();
        try (MockedConstruction<SseEmitter> ignored = mockConstruction(SseEmitter.class)) {
            SseEmitter emitter = hub.connect(101L, 0L);
            ArgumentCaptor<Runnable> callback = ArgumentCaptor.forClass(Runnable.class);
            verify(emitter).onCompletion(callback.capture());

            callback.getValue().run();

            assertEquals(0, hub.getConnectionCount(101L));
            verify(heartbeatFuture).cancel(false);
        }
    }

    @Test
    void timeoutCallbackRemovesConnection() throws Exception {
        stubHeartbeat();
        try (MockedConstruction<SseEmitter> ignored = mockConstruction(SseEmitter.class)) {
            SseEmitter emitter = hub.connect(101L, 0L);
            ArgumentCaptor<Runnable> callback = ArgumentCaptor.forClass(Runnable.class);
            verify(emitter).onTimeout(callback.capture());

            callback.getValue().run();

            assertEquals(0, hub.getConnectionCount(101L));
        }
    }

    @Test
    void errorCallbackRemovesConnection() throws Exception {
        stubHeartbeat();
        try (MockedConstruction<SseEmitter> ignored = mockConstruction(SseEmitter.class)) {
            SseEmitter emitter = hub.connect(101L, 0L);
            ArgumentCaptor<Consumer<Throwable>> callback = ArgumentCaptor.captor();
            verify(emitter).onError(callback.capture());

            callback.getValue().accept(new IllegalStateException("closed"));

            assertEquals(0, hub.getConnectionCount(101L));
        }
    }

    @Test
    void rejectsConnectionsBeyondPerUserLimit() throws Exception {
        stubHeartbeat();
        try (MockedConstruction<SseEmitter> ignored = mockConstruction(SseEmitter.class)) {
            for (int i = 0; i < NotificationSseHub.MAX_CONNECTIONS_PER_USER; i++) {
                hub.connect(101L, 0L);
            }

            BizException exception = assertThrows(BizException.class, () -> hub.connect(101L, 0L));

            assertEquals(ErrorCode.TOO_MANY_REQUESTS, exception.getErrorCode());
            assertEquals(NotificationSseHub.MAX_CONNECTIONS_PER_USER, hub.getConnectionCount(101L));
        }
    }

    @Test
    void schedulesHeartbeatEveryFifteenSeconds() throws Exception {
        AtomicReference<Runnable> heartbeatTask = new AtomicReference<>();
        doAnswer(invocation -> {
            heartbeatTask.set(invocation.getArgument(0));
            return heartbeatFuture;
        }).when(heartbeatScheduler).scheduleAtFixedRate(
                any(Runnable.class), eq(NotificationSseHub.HEARTBEAT_INTERVAL_SECONDS),
                eq(NotificationSseHub.HEARTBEAT_INTERVAL_SECONDS), eq(TimeUnit.SECONDS));

        try (MockedConstruction<SseEmitter> ignored = mockConstruction(SseEmitter.class)) {
            SseEmitter emitter = hub.connect(101L, 0L);
            clearInvocations(emitter);

            heartbeatTask.get().run();

            verify(emitter).send(any(SseEmitter.SseEventBuilder.class));
            verify(heartbeatScheduler).scheduleAtFixedRate(
                    any(Runnable.class), eq(15L), eq(15L), eq(TimeUnit.SECONDS));
        }
    }

    private void stubHeartbeat() throws Exception {
        doReturn(heartbeatFuture).when(heartbeatScheduler).scheduleAtFixedRate(
                any(Runnable.class), eq(NotificationSseHub.HEARTBEAT_INTERVAL_SECONDS),
                eq(NotificationSseHub.HEARTBEAT_INTERVAL_SECONDS), eq(TimeUnit.SECONDS));
    }
}
