package com.studyhub.app.service;

import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.GrowthConstants;

import com.studyhub.app.dto.growth.CheckinVO;
import com.studyhub.app.dto.growth.GrantBadgeRequest;
import com.studyhub.app.dto.growth.HonorBadgeVO;
import com.studyhub.app.dto.growth.PinBadgesRequest;
import com.studyhub.app.dto.growth.PinnedBadgeVO;
import com.studyhub.app.service.impl.UserGrowthServiceImpl;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.BadgeTier;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.model.HonorBadgeDef;
import com.studyhub.domain.model.SysAuditLog;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.model.UserHonorBadge;
import com.studyhub.domain.port.AuditLogRepository;
import com.studyhub.domain.port.UserGrowthRepository;
import com.studyhub.domain.port.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserGrowthServiceTest {

    @Mock
    private UserGrowthRepository userGrowthRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NotificationService notificationService;
    @Mock
    private AuditLogRepository auditLogRepository;
    @Mock
    private HonorBadgeProgressService honorBadgeProgressService;

    private UserGrowthService userGrowthService;

    @BeforeEach
    void setUp() {
        userGrowthService = new UserGrowthServiceImpl(
                userGrowthRepository, userRepository, notificationService, auditLogRepository, honorBadgeProgressService);
    }

    @Test
    void checkinIncrementsStreakWhenCheckedInYesterday() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        SysUser user = SysUser.builder().id(101L).streakDays(5).lastCheckinDate(yesterday).build();
        when(userRepository.findById(101L)).thenReturn(Optional.of(user));
        when(userGrowthRepository.insertCheckinIgnore(eq(101L), any(LocalDate.class))).thenReturn(true);

        CheckinVO vo = userGrowthService.checkin(101L);

        assertTrue(vo.isCheckedInToday());
        assertFalse(vo.isAlreadyCheckedIn());
        assertEquals(6, vo.getStreakDays());
        verify(userGrowthRepository).updateUserStreak(eq(101L), eq(6), any(LocalDate.class));
    }

    @Test
    void updatePinnedBadgesRejectsLockedBadge() {
        when(userGrowthRepository.listUserBadges(101L)).thenReturn(List.of(
                UserHonorBadge.builder().badgeCode(GrowthConstants.BADGE_FIRST_DOC).isUnlocked(true).build()
        ));

        PinBadgesRequest req = new PinBadgesRequest();
        req.setBadgeCodes(List.of(GrowthConstants.BADGE_COMMUNITY_BUILDER));

        BizException ex = assertThrows(BizException.class, () -> userGrowthService.updatePinnedBadges(101L, req));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }

    @Test
    void publicBadgeListFiltersLockedAndUnpinnedBadgesAndPreservesOrder() {
        when(userGrowthRepository.listAllBadgeDefs()).thenReturn(
                List.of(GrowthConstants.BADGE_FIRST_DOC, GrowthConstants.BADGE_FIRST_APPLAUSE, GrowthConstants.BADGE_CIRCLE_PIONEER, GrowthConstants.BADGE_ATTACHMENT_SHARER).stream()
                        .map(code -> HonorBadgeDef.builder().code(code).tier(BadgeTier.BRONZE.getCode()).build())
                        .toList());
        when(userGrowthRepository.listUserBadges(102L)).thenReturn(List.of(
                UserHonorBadge.builder().badgeCode(GrowthConstants.BADGE_FIRST_DOC).isUnlocked(true).isPinned(true).pinOrder(2).build(),
                UserHonorBadge.builder().badgeCode(GrowthConstants.BADGE_FIRST_APPLAUSE).isUnlocked(true).isPinned(true).pinOrder(1).build(),
                UserHonorBadge.builder().badgeCode(GrowthConstants.BADGE_CIRCLE_PIONEER).isUnlocked(true).isPinned(false).build(),
                UserHonorBadge.builder().badgeCode(GrowthConstants.BADGE_ATTACHMENT_SHARER).isUnlocked(false).isPinned(true).build()));

        assertEquals(List.of(GrowthConstants.BADGE_FIRST_APPLAUSE, GrowthConstants.BADGE_FIRST_DOC), userGrowthService.listPublicPinnedBadges(102L)
                .stream().map(PinnedBadgeVO::code).toList());
    }

    @Test
    void grantBadgeUnlocksNotifiesAndAudits() {
        when(userRepository.findById(102L)).thenReturn(Optional.of(SysUser.builder().id(102L).build()));
        when(userGrowthRepository.findBadgeDef(GrowthConstants.BADGE_COMMUNITY_BUILDER)).thenReturn(Optional.of(
                HonorBadgeDef.builder()
                        .code(GrowthConstants.BADGE_COMMUNITY_BUILDER)
                        .name("社区共建者")
                        .description("突出贡献")
                        .tier(BadgeTier.LEGEND.getCode())
                        .targetValue(1)
                        .isManual(true)
                        .build()
        ));

        AuthenticatedUser admin = new TestAuthenticatedUser(1L, "admin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.ADMIN), List.of());
        GrantBadgeRequest req = new GrantBadgeRequest();
        req.setUserId(102L);
        req.setBadgeCode(GrowthConstants.BADGE_COMMUNITY_BUILDER);
        req.setReason("贡献安全审计规范");

        userGrowthService.grantBadge(admin, req, "127.0.0.1");

        verify(userGrowthRepository).upsertUserBadgeUnlock(eq(102L), eq(GrowthConstants.BADGE_COMMUNITY_BUILDER), eq(1), any());
        verify(notificationService).sendNotification(eq(102L), eq(1L), eq(NotificationCategory.HONOR), any(), any(), any(), any(), any());
        verify(auditLogRepository).insert(any(SysAuditLog.class));
    }

    @Test
    void followSelfThrowsBadRequest() {
        BizException ex = assertThrows(BizException.class, () -> userGrowthService.followUser(101L, 101L));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }
}
