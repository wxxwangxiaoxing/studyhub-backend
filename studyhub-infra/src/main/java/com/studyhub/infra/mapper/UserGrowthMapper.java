package com.studyhub.infra.mapper;

import com.studyhub.domain.model.HonorBadgeDef;
import com.studyhub.domain.model.UserHonorBadge;
import com.studyhub.domain.model.UserReadLater;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface UserGrowthMapper {

    int insertCheckinIgnore(@Param("userId") Long userId, @Param("checkinDate") LocalDate checkinDate);

    void updateUserStreak(@Param("userId") Long userId,
                          @Param("streakDays") int streakDays,
                          @Param("lastCheckinDate") LocalDate lastCheckinDate);

    List<UserReadLater> selectReadLaterByUser(@Param("userId") Long userId);

    void insertReadLaterIgnore(UserReadLater item);

    void deleteReadLater(@Param("userId") Long userId,
                         @Param("itemKind") int itemKind,
                         @Param("refId") String refId);

    List<HonorBadgeDef> selectAllBadgeDefs();

    HonorBadgeDef selectBadgeDef(@Param("code") String code);

    List<UserHonorBadge> selectUserBadges(@Param("userId") Long userId);

    List<UserHonorBadge> selectUserBadgesByUserIds(@Param("userIds") List<Long> userIds);

    Long lockBadgeOwner(@Param("userId") Long userId);

    Map<String, Number> countHonorActivity(@Param("userId") Long userId,
                                           @Param("topicPinnedEvent") String topicPinnedEvent,
                                           @Param("topicPinDedupPattern") String topicPinDedupPattern);

    void saveBadgeProgress(@Param("userId") Long userId, @Param("badgeCode") String badgeCode,
                           @Param("currentValue") int currentValue);

    void upsertUserBadgeUnlock(@Param("userId") Long userId,
                               @Param("badgeCode") String badgeCode,
                               @Param("targetValue") int targetValue,
                               @Param("unlockedAt") LocalDateTime unlockedAt);

    void clearPinnedBadges(@Param("userId") Long userId);

    void setBadgePinned(@Param("userId") Long userId,
                        @Param("badgeCode") String badgeCode,
                        @Param("pinOrder") int pinOrder);

    void insertFollowIgnore(@Param("followerId") Long followerId, @Param("followeeId") Long followeeId);

    void deleteFollow(@Param("followerId") Long followerId, @Param("followeeId") Long followeeId);
}
