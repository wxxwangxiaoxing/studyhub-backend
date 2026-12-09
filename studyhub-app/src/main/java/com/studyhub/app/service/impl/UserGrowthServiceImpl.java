package com.studyhub.app.service.impl;

import com.studyhub.app.dto.growth.CheckinVO;
import com.studyhub.app.dto.growth.GrantBadgeRequest;
import com.studyhub.app.dto.growth.HonorBadgeVO;
import com.studyhub.app.dto.growth.PinBadgesRequest;
import com.studyhub.app.dto.growth.PinnedBadgeVO;
import com.studyhub.app.dto.growth.ReadLaterRequest;
import com.studyhub.app.dto.growth.ReadLaterVO;
import com.studyhub.app.service.NotificationService;
import com.studyhub.app.service.HonorBadgeProgressService;
import com.studyhub.app.service.UserGrowthService;
import com.studyhub.common.constant.GrowthConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.BadgeTier;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.enums.ReadLaterKind;
import com.studyhub.domain.model.HonorBadgeDef;
import com.studyhub.domain.model.SysAuditLog;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.model.UserHonorBadge;
import com.studyhub.domain.model.UserReadLater;
import com.studyhub.domain.port.AuditLogRepository;
import com.studyhub.domain.port.UserGrowthRepository;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.common.auth.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 个人成长域服务实现。
 */
@Service
@RequiredArgsConstructor
public class UserGrowthServiceImpl implements UserGrowthService {

    private final UserGrowthRepository userGrowthRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final AuditLogRepository auditLogRepository;
    private final HonorBadgeProgressService honorBadgeProgressService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CheckinVO checkin(Long userId) {
        SysUser user = userRepository.findById(userId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, GrowthConstants.MSG_TARGET_USER_NOT_FOUND));

        LocalDate today = LocalDate.now();
        boolean inserted = userGrowthRepository.insertCheckinIgnore(userId, today);
        int currentStreak = user.getStreakDays() == null ? 0 : user.getStreakDays();

        if (!inserted) {
            return CheckinVO.builder()
                    .checkedInToday(true)
                    .streakDays(currentStreak)
                    .alreadyCheckedIn(true)
                    .build();
        }

        int nextStreak = today.minusDays(1).equals(user.getLastCheckinDate()) ? currentStreak + 1 : 1;
        userGrowthRepository.updateUserStreak(userId, nextStreak, today);
        return CheckinVO.builder()
                .checkedInToday(true)
                .streakDays(nextStreak)
                .alreadyCheckedIn(false)
                .build();
    }

    @Override
    public List<ReadLaterVO> listReadLater(Long userId) {
        return userGrowthRepository.listReadLater(userId).stream()
                .map(this::toReadLaterVO)
                .toList();
    }

    @Override
    public ReadLaterVO addReadLater(Long userId, ReadLaterRequest request) {
        ReadLaterKind kind = ReadLaterKind.fromNameOrNull(request.getItemKind());
        if (kind == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, GrowthConstants.MSG_INVALID_READ_LATER_KIND);
        }

        UserReadLater entity = UserReadLater.builder()
                .id("rl-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14))
                .userId(userId)
                .itemKind(kind.getCode())
                .refId(request.getRefId().trim())
                .title(request.getTitle().trim())
                .sourceLabel(request.getSourceLabel() == null ? "" : request.getSourceLabel().trim())
                .targetUrl(request.getTargetUrl().trim())
                .isExternal(Boolean.TRUE.equals(request.getIsExternal()))
                .createdAt(LocalDateTime.now())
                .build();
        userGrowthRepository.insertReadLaterIgnore(entity);
        return toReadLaterVO(entity);
    }

    @Override
    public void removeReadLater(Long userId, String itemKind, String refId) {
        ReadLaterKind kind = ReadLaterKind.fromNameOrNull(itemKind);
        if (kind == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, GrowthConstants.MSG_INVALID_READ_LATER_KIND);
        }
        userGrowthRepository.deleteReadLater(userId, kind.getCode(), refId.trim());
    }

    @Override
    public List<HonorBadgeVO> listMyBadges(Long userId) {
        honorBadgeProgressService.refresh(userId);
        return readMyBadges(userId);
    }

    private List<HonorBadgeVO> readMyBadges(Long userId) {
        List<HonorBadgeDef> defs = userGrowthRepository.listAllBadgeDefs();
        Map<String, UserHonorBadge> userMap = userGrowthRepository.listUserBadges(userId).stream()
                .collect(Collectors.toMap(UserHonorBadge::getBadgeCode, Function.identity(), (a, b) -> a));

        return defs.stream().map(def -> {
            UserHonorBadge ub = userMap.get(def.getCode());
            return HonorBadgeVO.builder()
                    .code(def.getCode())
                    .name(def.getName())
                    .description(def.getDescription())
                    .category(def.getCategory())
                    .tier(BadgeTier.fromCode(def.getTier()).name())
                    .imagePath(def.getImagePath())
                    .currentValue(ub == null || ub.getCurrentValue() == null ? 0 : ub.getCurrentValue())
                    .targetValue(def.getTargetValue())
                    .isUnlocked(ub != null && Boolean.TRUE.equals(ub.getIsUnlocked()))
                    .unlockedAt(ub == null ? null : ub.getUnlockedAt())
                    .isPinned(ub != null && Boolean.TRUE.equals(ub.getIsPinned()))
                    .pinOrder(ub == null ? null : ub.getPinOrder())
                    .isManual(Boolean.TRUE.equals(def.getIsManual()))
                    .build();
        }).toList();
    }

    @Override
    public List<PinnedBadgeVO> listPublicPinnedBadges(Long userId) {
        Map<String, HonorBadgeDef> definitions = userGrowthRepository.listAllBadgeDefs().stream()
                .collect(Collectors.toMap(HonorBadgeDef::getCode, Function.identity()));
        return userGrowthRepository.listUserBadges(userId).stream()
                .filter(b -> Boolean.TRUE.equals(b.getIsUnlocked()) && Boolean.TRUE.equals(b.getIsPinned()))
                .filter(b -> definitions.containsKey(b.getBadgeCode()))
                .sorted(Comparator.comparing(UserHonorBadge::getPinOrder, Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(GrowthConstants.MAX_PINNED_BADGES)
                .map(b -> {
                    HonorBadgeDef definition = definitions.get(b.getBadgeCode());
                    return new PinnedBadgeVO(definition.getCode(), definition.getName(), definition.getDescription(),
                            BadgeTier.fromCode(definition.getTier()).name(), definition.getImagePath(), b.getUnlockedAt());
                })
                .toList();
    }

    @Override
    public Map<Long, List<PinnedBadgeVO>> listPublicPinnedBadgesBatch(List<Long> userIds) {
        List<Long> ids = userIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<String, HonorBadgeDef> definitions = userGrowthRepository.listAllBadgeDefs().stream()
                .collect(Collectors.toMap(HonorBadgeDef::getCode, Function.identity()));
        Map<Long, List<PinnedBadgeVO>> result = ids.stream()
                .collect(Collectors.toMap(Function.identity(), ignored -> new java.util.ArrayList<>(), (a, b) -> a));
        userGrowthRepository.listUserBadges(ids).stream()
                .filter(b -> Boolean.TRUE.equals(b.getIsUnlocked()) && Boolean.TRUE.equals(b.getIsPinned()))
                .filter(b -> definitions.containsKey(b.getBadgeCode()))
                .sorted(Comparator.comparing(UserHonorBadge::getUserId)
                        .thenComparing(UserHonorBadge::getPinOrder, Comparator.nullsLast(Comparator.naturalOrder())))
                .forEach(badge -> {
                    HonorBadgeDef definition = definitions.get(badge.getBadgeCode());
                    result.computeIfAbsent(badge.getUserId(), ignored -> new java.util.ArrayList<>()).add(
                            new PinnedBadgeVO(definition.getCode(), definition.getName(), definition.getDescription(),
                                    BadgeTier.fromCode(definition.getTier()).name(), definition.getImagePath(), badge.getUnlockedAt()));
                });
        result.values().forEach(items -> {
            if (items.size() > GrowthConstants.MAX_PINNED_BADGES) {
                items.subList(GrowthConstants.MAX_PINNED_BADGES, items.size()).clear();
            }
        });
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<HonorBadgeVO> updatePinnedBadges(Long userId, PinBadgesRequest request) {
        List<String> cleanCodes = request.getBadgeCodes() == null
                ? Collections.emptyList()
                : request.getBadgeCodes().stream()
                .filter(c -> c != null && !c.isBlank())
                .map(String::trim)
                .distinct()
                .toList();

        if (cleanCodes.size() > GrowthConstants.MAX_PINNED_BADGES) {
            throw new BizException(ErrorCode.BAD_REQUEST, GrowthConstants.MSG_TOO_MANY_PINNED_BADGES);
        }

        userGrowthRepository.lockBadgeOwner(userId);

        if (!cleanCodes.isEmpty()) {
            Set<String> unlockedCodes = userGrowthRepository.listUserBadges(userId).stream()
                    .filter(b -> Boolean.TRUE.equals(b.getIsUnlocked()))
                    .map(UserHonorBadge::getBadgeCode)
                    .collect(Collectors.toSet());
            for (String code : cleanCodes) {
                if (!unlockedCodes.contains(code)) {
                    throw new BizException(ErrorCode.BAD_REQUEST, GrowthConstants.MSG_BADGE_NOT_UNLOCKED);
                }
            }
        }

        userGrowthRepository.replacePinnedBadges(userId, cleanCodes);
        return readMyBadges(userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void grantBadge(AuthenticatedUser admin, GrantBadgeRequest request, String clientIp) {
        userGrowthRepository.lockBadgeOwner(request.getUserId());
        userRepository.findById(request.getUserId())
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, GrowthConstants.MSG_TARGET_USER_NOT_FOUND));
        HonorBadgeDef badge = userGrowthRepository.findBadgeDef(request.getBadgeCode().trim())
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, GrowthConstants.MSG_BADGE_NOT_FOUND));
        boolean alreadyUnlocked = userGrowthRepository.listUserBadges(request.getUserId()).stream()
                .anyMatch(existing -> badge.getCode().equals(existing.getBadgeCode())
                        && Boolean.TRUE.equals(existing.getIsUnlocked()));
        if (alreadyUnlocked) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        userGrowthRepository.upsertUserBadgeUnlock(
                request.getUserId(), badge.getCode(), badge.getTargetValue(), now);

        String reason = request.getReason() == null ? "" : request.getReason().trim();
        notificationService.sendNotification(
                request.getUserId(),
                request.getUserId().equals(admin.getUserId()) ? null : admin.getUserId(),
                NotificationCategory.HONOR,
                GrowthConstants.EVENT_BADGE_GRANTED,
                "恭喜你获得荣誉徽章「" + badge.getName() + "」",
                reason.isBlank() ? badge.getDescription() : reason,
                "/profile",
                "BADGE:" + badge.getCode()
        );

        auditLogRepository.insert(SysAuditLog.builder()
                .id("aud-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14))
                .operatorId(admin.getUserId())
                .actionType(GrowthConstants.ACTION_BADGE_GRANT)
                .target("USER:" + request.getUserId() + ":BADGE:" + badge.getCode())
                .detail(reason)
                .clientIp(clientIp == null ? "" : clientIp)
                .createdAt(now)
                .build());
    }

    @Override
    public void followUser(Long followerId, Long followeeId) {
        if (followerId.equals(followeeId)) {
            throw new BizException(ErrorCode.BAD_REQUEST, GrowthConstants.MSG_CANNOT_FOLLOW_SELF);
        }
        userRepository.findById(followeeId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, GrowthConstants.MSG_TARGET_USER_NOT_FOUND));
        userGrowthRepository.followUserIgnore(followerId, followeeId);
    }

    @Override
    public void unfollowUser(Long followerId, Long followeeId) {
        userGrowthRepository.unfollowUser(followerId, followeeId);
    }

    private ReadLaterVO toReadLaterVO(UserReadLater item) {
        return ReadLaterVO.builder()
                .id(item.getId())
                .itemKind(ReadLaterKind.fromCode(item.getItemKind()).name())
                .refId(item.getRefId())
                .title(item.getTitle())
                .sourceLabel(item.getSourceLabel())
                .targetUrl(item.getTargetUrl())
                .isExternal(Boolean.TRUE.equals(item.getIsExternal()))
                .createdAt(item.getCreatedAt())
                .build();
    }
}
