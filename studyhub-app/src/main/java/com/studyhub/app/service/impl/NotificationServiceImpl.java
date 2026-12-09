package com.studyhub.app.service.impl;

import com.studyhub.app.dto.notification.NotificationQueryRequest;
import com.studyhub.app.dto.notification.NotificationVO;
import com.studyhub.app.dto.notification.UnreadCountVO;
import com.studyhub.app.service.NotificationService;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.constant.NotificationConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.event.DomainEventPublisher;
import com.studyhub.domain.event.NotificationCreatedEvent;
import com.studyhub.domain.event.NotificationStateChangedEvent;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.model.UserNotification;
import com.studyhub.domain.port.NotificationRepository;
import com.studyhub.domain.port.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 站内通知服务实现。
 */
@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final DomainEventPublisher domainEventPublisher;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void sendNotification(Long recipientId,
                                 Long actorId,
                                 NotificationCategory category,
                                 String eventType,
                                 String title,
                                 String contentPreview,
                                 String targetRoute,
                                 String dedupKey) {
        if (recipientId == null || Objects.equals(recipientId, actorId)) {
            return;
        }
        String preview = contentPreview == null ? "" : contentPreview.trim();
        if (preview.length() > NotificationConstants.PREVIEW_MAX_LENGTH) {
            preview = preview.substring(0, NotificationConstants.PREVIEW_MAX_LENGTH);
        }

        UserNotification notification = UserNotification.builder()
                .id("ntf-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16))
                .recipientId(recipientId)
                .actorId(actorId)
                .category(category.getCode())
                .eventType(eventType)
                .title(title)
                .contentPreview(preview)
                .targetRoute(targetRoute)
                .isRead(false)
                .dedupKey(dedupKey == null || dedupKey.isBlank() ? null : dedupKey.trim())
                .build();
        int inserted = notificationRepository.insertIgnore(notification);
        if (inserted <= 0) {
            return;
        }
        publishAfterCommit(new NotificationCreatedEvent(
                notification.getId(), recipientId, notificationRepository.countUnreadTotal(recipientId)));
    }

    @Override
    public UnreadCountVO getUnreadCount(Long userId) {
        long total = notificationRepository.countUnreadTotal(userId);
        Map<Integer, Long> rawCounts = notificationRepository.countUnreadGroupByCategory(userId);
        Map<String, Long> byCategory = new LinkedHashMap<>();
        for (NotificationCategory cat : NotificationCategory.values()) {
            byCategory.put(cat.name(), rawCounts.getOrDefault(cat.getCode(), 0L));
        }
        return UnreadCountVO.builder()
                .total(total)
                .byCategory(byCategory)
                .build();
    }

    @Override
    public PageResult<NotificationVO> listNotifications(Long userId, NotificationQueryRequest query) {
        NotificationCategory cat = NotificationCategory.fromNameOrNull(query.getCategory());
        Integer categoryCode = cat == null ? null : cat.getCode();
        PageResult<UserNotification> page = notificationRepository.pageByRecipient(
                userId, categoryCode, query.isUnreadOnly(), query);

        List<UserNotification> records = page.getItems();
        if (records.isEmpty()) {
            return PageResult.of(Collections.emptyList(), page.getTotal(), page.getPage(), page.getSize());
        }

        Set<Long> actorIds = records.stream()
                .map(UserNotification::getActorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, SysUser> actorMap = actorIds.isEmpty()
                ? Collections.emptyMap()
                : userRepository.findByIds(actorIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));

        List<NotificationVO> items = records.stream().map(n -> {
            SysUser actor = n.getActorId() == null ? null : actorMap.get(n.getActorId());
            return NotificationVO.builder()
                    .id(n.getId())
                    .actorId(n.getActorId())
                    .actorName(actor == null ? "" : actor.getDisplayName())
                    .actorAvatar(actor == null ? "" : actor.getAvatar())
                    .category(NotificationCategory.fromCode(n.getCategory()).name())
                    .eventType(n.getEventType())
                    .title(n.getTitle())
                    .contentPreview(n.getContentPreview())
                    .targetRoute(n.getTargetRoute())
                    .isRead(Boolean.TRUE.equals(n.getIsRead()))
                    .createdAt(n.getCreatedAt())
                    .build();
        }).toList();

        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markRead(Long userId, String notificationId) {
        if (notificationRepository.markRead(notificationId, userId)) {
            publishStateChangedAfterCommit(userId);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int markAllRead(Long userId, String category) {
        NotificationCategory cat = NotificationCategory.fromNameOrNull(category);
        int updated = notificationRepository.markAllRead(userId, cat == null ? null : cat.getCode());
        if (updated > 0) {
            publishStateChangedAfterCommit(userId);
        }
        return updated;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteNotification(Long userId, String notificationId) {
        if (!notificationRepository.deleteById(notificationId, userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, NotificationConstants.MSG_NOTIFICATION_NOT_FOUND);
        }
        publishStateChangedAfterCommit(userId);
    }

    private void publishStateChangedAfterCommit(Long userId) {
        publishAfterCommit(new NotificationStateChangedEvent(
                userId, notificationRepository.countUnreadTotal(userId)));
    }

    private void publishAfterCommit(Object event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    domainEventPublisher.publish(event);
                }
            });
            return;
        }
        domainEventPublisher.publish(event);
    }
}
