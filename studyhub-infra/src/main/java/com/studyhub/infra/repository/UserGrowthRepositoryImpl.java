package com.studyhub.infra.repository;

import com.studyhub.common.constant.CircleConstants;
import com.studyhub.common.constant.GrowthConstants;
import com.studyhub.domain.model.HonorBadgeDef;
import com.studyhub.domain.model.UserHonorBadge;
import com.studyhub.domain.model.UserReadLater;
import com.studyhub.domain.port.UserGrowthRepository;
import com.studyhub.infra.mapper.UserGrowthMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class UserGrowthRepositoryImpl implements UserGrowthRepository {

    private final UserGrowthMapper userGrowthMapper;

    @Override
    public boolean insertCheckinIgnore(Long userId, LocalDate checkinDate) {
        return userGrowthMapper.insertCheckinIgnore(userId, checkinDate) > 0;
    }

    @Override
    public void updateUserStreak(Long userId, int streakDays, LocalDate lastCheckinDate) {
        userGrowthMapper.updateUserStreak(userId, streakDays, lastCheckinDate);
    }

    @Override
    public List<UserReadLater> listReadLater(Long userId) {
        return userGrowthMapper.selectReadLaterByUser(userId);
    }

    @Override
    public void insertReadLaterIgnore(UserReadLater item) {
        userGrowthMapper.insertReadLaterIgnore(item);
    }

    @Override
    public void deleteReadLater(Long userId, int itemKind, String refId) {
        userGrowthMapper.deleteReadLater(userId, itemKind, refId);
    }

    @Override
    public List<HonorBadgeDef> listAllBadgeDefs() {
        return userGrowthMapper.selectAllBadgeDefs();
    }

    @Override
    public Optional<HonorBadgeDef> findBadgeDef(String code) {
        return Optional.ofNullable(userGrowthMapper.selectBadgeDef(code));
    }

    @Override
    public List<UserHonorBadge> listUserBadges(Long userId) {
        return userGrowthMapper.selectUserBadges(userId);
    }

    @Override
    public List<UserHonorBadge> listUserBadges(java.util.Collection<Long> userIds) {
        return userIds.isEmpty() ? List.of() : userGrowthMapper.selectUserBadgesByUserIds(userIds.stream().toList());
    }

    @Override
    public boolean lockBadgeOwner(Long userId) {
        return userGrowthMapper.lockBadgeOwner(userId) != null;
    }

    @Override
    public Map<String, Number> countHonorActivity(Long userId) {
        Map<String, Number> metrics = userGrowthMapper.countHonorActivity(
                userId, CircleConstants.EVENT_TOPIC_PINNED, CircleConstants.DEDUP_TOPIC_PIN_PATTERN);
        Map<String, Number> counts = new HashMap<>();
        counts.put(GrowthConstants.BADGE_PROLIFIC_AUTHOR, metrics.getOrDefault("DOC_COUNT", 0));
        counts.put(GrowthConstants.BADGE_ATTACHMENT_SHARER, metrics.getOrDefault("ATTACHMENT_DOC_COUNT", 0));
        counts.put(GrowthConstants.BADGE_CIRCLE_PIONEER, metrics.getOrDefault("CIRCLE_ACTIVITY", 0));
        counts.put(GrowthConstants.BADGE_HELPFUL_MENTOR, metrics.getOrDefault("HELPFUL_COMMENT_COUNT", 0));
        counts.put(GrowthConstants.BADGE_ESSENCE_CREATOR, metrics.getOrDefault("PINNED_TOPIC_COUNT", 0));
        counts.put(GrowthConstants.BADGE_FIRST_APPLAUSE, metrics.getOrDefault("APPLAUSE_COUNT", 0));
        return counts;
    }

    @Override
    public void saveBadgeProgress(Long userId, String badgeCode, int currentValue) {
        userGrowthMapper.saveBadgeProgress(userId, badgeCode, currentValue);
    }

    @Override
    public void upsertUserBadgeUnlock(Long userId, String badgeCode, int targetValue, LocalDateTime unlockedAt) {
        userGrowthMapper.upsertUserBadgeUnlock(userId, badgeCode, targetValue, unlockedAt);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void replacePinnedBadges(Long userId, List<String> badgeCodes) {
        userGrowthMapper.clearPinnedBadges(userId);
        for (int i = 0; i < badgeCodes.size(); i++) {
            userGrowthMapper.setBadgePinned(userId, badgeCodes.get(i), i + 1);
        }
    }

    @Override
    public void followUserIgnore(Long followerId, Long followeeId) {
        userGrowthMapper.insertFollowIgnore(followerId, followeeId);
    }

    @Override
    public void unfollowUser(Long followerId, Long followeeId) {
        userGrowthMapper.deleteFollow(followerId, followeeId);
    }
}
