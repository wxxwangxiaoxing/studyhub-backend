package com.studyhub.app.service;

import com.studyhub.common.constant.GrowthConstants;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.model.HonorBadgeDef;
import com.studyhub.domain.model.UserHonorBadge;
import com.studyhub.domain.port.UserGrowthRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HonorBadgeProgressServiceTest {

    @Test
    void unlocksFirstDocumentOnceAndKeepsUnlockedStateWhenProgressFalls() {
        UserGrowthRepository repository = mock(UserGrowthRepository.class);
        NotificationService notifications = mock(NotificationService.class);
        HonorBadgeProgressService service = new HonorBadgeProgressService(repository, notifications);
        long userId = 42L;
        when(repository.lockBadgeOwner(userId)).thenReturn(true);
        when(repository.listAllBadgeDefs()).thenReturn(List.of(
                HonorBadgeDef.builder().code(GrowthConstants.BADGE_FIRST_DOC).name("初露锋芒").description("发布首篇文档").targetValue(1).build(),
                HonorBadgeDef.builder().code(GrowthConstants.BADGE_PROLIFIC_AUTHOR).targetValue(10).build()));
        when(repository.listUserBadges(userId)).thenReturn(List.of(), List.of(
                UserHonorBadge.builder().badgeCode(GrowthConstants.BADGE_FIRST_DOC).isUnlocked(true).currentValue(1).build(),
                UserHonorBadge.builder().badgeCode(GrowthConstants.BADGE_PROLIFIC_AUTHOR).isUnlocked(false).currentValue(1).build()));
        when(repository.countHonorActivity(userId)).thenReturn(
                Map.<String, Number>of(GrowthConstants.BADGE_PROLIFIC_AUTHOR, 1L), Map.<String, Number>of(GrowthConstants.BADGE_PROLIFIC_AUTHOR, 0L));

        service.refresh(userId);
        service.refresh(userId);

        verify(repository, times(1)).upsertUserBadgeUnlock(eq(userId), eq(GrowthConstants.BADGE_FIRST_DOC), eq(1), any(LocalDateTime.class));
        verify(repository).saveBadgeProgress(userId, GrowthConstants.BADGE_PROLIFIC_AUTHOR, 1);
        verify(repository).saveBadgeProgress(userId, GrowthConstants.BADGE_PROLIFIC_AUTHOR, 0);
        verify(notifications, times(1)).sendNotification(eq(userId), isNull(), eq(NotificationCategory.HONOR),
                eq(GrowthConstants.EVENT_BADGE_GRANTED), eq("恭喜你获得荣誉徽章「初露锋芒」"),
                eq("发布首篇文档"), eq("/profile"), eq("BADGE:FIRST_DOC"));
    }
}
