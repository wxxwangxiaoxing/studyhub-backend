package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.CircleJoinRequest;
import com.studyhub.domain.model.StudyCircle;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 学习圈子、成员与入圈审批仓储接口。
 */
public interface CircleRepository {

    PageResult<StudyCircle> pageCircles(String category, Boolean recommended, Long joinedUserId, PageQuery pageQuery);

    Optional<StudyCircle> findById(String id);

    Optional<StudyCircle> findByIdForUpdate(String id);

    List<StudyCircle> findByIds(Collection<String> ids);

    void insertCircleWithOwner(StudyCircle circle);

    void updateJoinPolicy(String circleId, int joinPolicy);

    boolean isMember(String circleId, Long userId);

    Set<String> findJoinedCircleIds(Long userId, List<String> circleIds);

    void joinCircle(String circleId, Long userId, int memberRole);

    void leaveCircle(String circleId, Long userId);

    void adjustTopicCount(String circleId, int delta);

    Optional<CircleJoinRequest> findPendingRequest(String circleId, Long applicantId);

    Set<String> findPendingCircleIds(Long applicantId, List<String> circleIds);

    Optional<CircleJoinRequest> findJoinRequestById(String reqId);

    Optional<CircleJoinRequest> findJoinRequestByIdForUpdate(String reqId);

    List<CircleJoinRequest> listJoinRequests(String circleId, Integer status);

    void insertJoinRequest(CircleJoinRequest request);

    void deletePendingJoinRequest(String circleId, Long applicantId);

    int reviewJoinRequest(String reqId, int status, Long reviewerId, LocalDateTime reviewedAt,
                          String reviewNote, boolean addMember);

    int updateAdminSettings(String circleId,
                            Long expectedOwnerId, Integer expectedJoinPolicy,
                            Integer expectedStatus, Boolean expectedRecommended,
                            Long ownerId, Integer joinPolicy, Integer status, Boolean recommended);
}
