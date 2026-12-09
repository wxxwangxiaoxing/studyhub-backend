package com.studyhub.app.service;

import com.studyhub.common.constant.NotificationConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.event.DomainEventPublisher;
import com.studyhub.domain.event.NotificationCreatedEvent;
import com.studyhub.domain.event.NotificationStateChangedEvent;
import com.studyhub.domain.model.UserNotification;
import com.studyhub.domain.port.NotificationRepository;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.app.service.impl.NotificationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceEventTest {

    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private DomainEventPublisher domainEventPublisher;

    private NotificationService notificationService;
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        notificationService = new NotificationServiceImpl(
                notificationRepository, userRepository, domainEventPublisher);
        PlatformTransactionManager transactionManager = new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction() {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {
            }

            @Override
            protected void doCommit(DefaultTransactionStatus status) {
            }

            @Override
            protected void doRollback(DefaultTransactionStatus status) {
            }
        };
        transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Test
    void createdEventIsPublishedExactlyOnceAfterCommit() {
        when(notificationRepository.insertIgnore(any(UserNotification.class))).thenReturn(1);
        when(notificationRepository.countUnreadTotal(101L)).thenReturn(3L);

        transactionTemplate.executeWithoutResult(status -> {
            sendNotification();
            verifyNoInteractions(domainEventPublisher);
        });

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(domainEventPublisher, times(1)).publish(captor.capture());
        NotificationCreatedEvent event = assertInstanceOf(NotificationCreatedEvent.class, captor.getValue());
        assertEquals(101L, event.recipientId());
        assertEquals(3L, event.unreadCount());
        assertEquals(true, event.notificationId().startsWith("ntf-"));
    }

    @Test
    void duplicateInsertDoesNotPublishCreatedEvent() {
        when(notificationRepository.insertIgnore(any(UserNotification.class))).thenReturn(0);

        sendNotification();

        verify(notificationRepository, never()).countUnreadTotal(any());
        verifyNoInteractions(domainEventPublisher);
    }

    @Test
    void rolledBackInsertDoesNotPublishCreatedEvent() {
        when(notificationRepository.insertIgnore(any(UserNotification.class))).thenReturn(1);
        when(notificationRepository.countUnreadTotal(101L)).thenReturn(3L);

        transactionTemplate.executeWithoutResult(status -> {
            sendNotification();
            status.setRollbackOnly();
        });

        verifyNoInteractions(domainEventPublisher);
    }

    @Test
    void markReadPublishesStateEventOnlyAfterCommit() {
        when(notificationRepository.markRead("ntf-1", 101L)).thenReturn(true);
        when(notificationRepository.countUnreadTotal(101L)).thenReturn(2L);

        transactionTemplate.executeWithoutResult(status -> {
            notificationService.markRead(101L, "ntf-1");
            verifyNoInteractions(domainEventPublisher);
        });

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(domainEventPublisher, times(1)).publish(captor.capture());
        NotificationStateChangedEvent event = assertInstanceOf(NotificationStateChangedEvent.class, captor.getValue());
        assertEquals(101L, event.recipientId());
        assertEquals(2L, event.unreadCount());
    }

    @Test
    void markAllReadPublishesStateEventOnlyWhenRowsChanged() {
        when(notificationRepository.markAllRead(101L, null)).thenReturn(4);
        when(notificationRepository.countUnreadTotal(101L)).thenReturn(0L);

        transactionTemplate.executeWithoutResult(status -> notificationService.markAllRead(101L, "ALL"));

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(domainEventPublisher, times(1)).publish(captor.capture());
        assertEquals(0L, assertInstanceOf(NotificationStateChangedEvent.class, captor.getValue()).unreadCount());
    }

    @Test
    void deletePublishesStateEventOnlyAfterSuccessfulDeleteAndCommit() {
        when(notificationRepository.deleteById("ntf-1", 101L)).thenReturn(true);
        when(notificationRepository.countUnreadTotal(101L)).thenReturn(1L);

        transactionTemplate.executeWithoutResult(status -> {
            notificationService.deleteNotification(101L, "ntf-1");
            verifyNoInteractions(domainEventPublisher);
        });

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(domainEventPublisher, times(1)).publish(captor.capture());
        NotificationStateChangedEvent event = assertInstanceOf(NotificationStateChangedEvent.class, captor.getValue());
        assertEquals(101L, event.recipientId());
        assertEquals(1L, event.unreadCount());
    }

    @Test
    void missingDeleteDoesNotPublishStateEvent() {
        when(notificationRepository.deleteById("ntf-1", 101L)).thenReturn(false);

        assertThrows(BizException.class, () -> notificationService.deleteNotification(101L, "ntf-1"));

        verifyNoInteractions(domainEventPublisher);
    }

    private void sendNotification() {
        notificationService.sendNotification(
                101L,
                102L,
                NotificationCategory.INTERACTION,
                NotificationConstants.EVENT_DOC_COMMENT,
                "新评论",
                "评论预览",
                "/docs/doc-1",
                "DOC_COMMENT:doc-1:102");
    }
}
