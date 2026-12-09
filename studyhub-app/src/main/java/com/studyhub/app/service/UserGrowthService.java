package com.studyhub.app.service;

import com.studyhub.app.dto.growth.CheckinVO;
import com.studyhub.app.dto.growth.GrantBadgeRequest;
import com.studyhub.app.dto.growth.HonorBadgeVO;
import com.studyhub.app.dto.growth.PinBadgesRequest;
import com.studyhub.app.dto.growth.PinnedBadgeVO;
import com.studyhub.app.dto.growth.ReadLaterRequest;
import com.studyhub.app.dto.growth.ReadLaterVO;
import com.studyhub.common.auth.AuthenticatedUser;

import java.util.List;
import java.util.Map;

/**
 * 个人成长域（签到、稍后阅读、荣誉墙、关注）服务接口。
 */
public interface UserGrowthService {

    CheckinVO checkin(Long userId);

    List<ReadLaterVO> listReadLater(Long userId);

    ReadLaterVO addReadLater(Long userId, ReadLaterRequest request);

    void removeReadLater(Long userId, String itemKind, String refId);

    List<HonorBadgeVO> listMyBadges(Long userId);

    List<PinnedBadgeVO> listPublicPinnedBadges(Long userId);

    Map<Long, List<PinnedBadgeVO>> listPublicPinnedBadgesBatch(List<Long> userIds);

    List<HonorBadgeVO> updatePinnedBadges(Long userId, PinBadgesRequest request);

    void grantBadge(AuthenticatedUser admin, GrantBadgeRequest request, String clientIp);

    void followUser(Long followerId, Long followeeId);

    void unfollowUser(Long followerId, Long followeeId);
}
