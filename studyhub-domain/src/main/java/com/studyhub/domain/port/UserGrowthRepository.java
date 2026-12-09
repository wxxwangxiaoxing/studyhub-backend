package com.studyhub.domain.port;

import com.studyhub.domain.model.HonorBadgeDef;
import com.studyhub.domain.model.UserHonorBadge;
import com.studyhub.domain.model.UserReadLater;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 个人成长域仓储接口（签到、稍后阅读、荣誉墙、关注）。
 */
public interface UserGrowthRepository {

    boolean insertCheckinIgnore(Long userId, LocalDate checkinDate);

    void updateUserStreak(Long userId, int streakDays, LocalDate lastCheckinDate);

    List<UserReadLater> listReadLater(Long userId);

    void insertReadLaterIgnore(UserReadLater item);

    void deleteReadLater(Long userId, int itemKind, String refId);

    List<HonorBadgeDef> listAllBadgeDefs();

    Optional<HonorBadgeDef> findBadgeDef(String code);

    List<UserHonorBadge> listUserBadges(Long userId);

    List<UserHonorBadge> listUserBadges(java.util.Collection<Long> userIds);

    boolean lockBadgeOwner(Long userId);

    Map<String, Number> countHonorActivity(Long userId);

    void saveBadgeProgress(Long userId, String badgeCode, int currentValue);

    void upsertUserBadgeUnlock(Long userId, String badgeCode, int targetValue, LocalDateTime unlockedAt);

    void replacePinnedBadges(Long userId, List<String> badgeCodes);

    void followUserIgnore(Long followerId, Long followeeId);

    void unfollowUser(Long followerId, Long followeeId);
}
