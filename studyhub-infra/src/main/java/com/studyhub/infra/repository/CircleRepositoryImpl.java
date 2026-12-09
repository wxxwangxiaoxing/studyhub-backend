package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.enums.CircleJoinStatus;
import com.studyhub.domain.enums.CircleMemberRole;
import com.studyhub.domain.model.CircleJoinRequest;
import com.studyhub.domain.model.StudyCircle;
import com.studyhub.domain.port.CircleRepository;
import com.studyhub.infra.mapper.StudyCircleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
@RequiredArgsConstructor
public class CircleRepositoryImpl implements CircleRepository {

    private final StudyCircleMapper studyCircleMapper;

    @Override
    public PageResult<StudyCircle> pageCircles(String category, Boolean recommended, Long joinedUserId, PageQuery pageQuery) {
        int page = pageQuery.clampPage();
        int size = pageQuery.clampSize();
        long total = studyCircleMapper.countCircles(category, recommended, joinedUserId);
        if (total == 0) {
            return PageResult.of(Collections.emptyList(), 0L, page, size);
        }
        List<StudyCircle> items = studyCircleMapper.selectCircles(
                category, recommended, joinedUserId, pageQuery.getOffset(), size);
        return PageResult.of(items, total, page, size);
    }

    @Override
    public Optional<StudyCircle> findById(String id) {
        return Optional.ofNullable(studyCircleMapper.selectById(id));
    }

    @Override
    public Optional<StudyCircle> findByIdForUpdate(String id) {
        return Optional.ofNullable(studyCircleMapper.selectByIdForUpdate(id));
    }

    @Override
    public List<StudyCircle> findByIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        return studyCircleMapper.selectByIds(ids);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void insertCircleWithOwner(StudyCircle circle) {
        studyCircleMapper.insertCircle(circle);
        studyCircleMapper.insertMemberIgnore(circle.getId(), circle.getOwnerId(), CircleMemberRole.OWNER.getCode());
    }

    @Override
    public void updateJoinPolicy(String circleId, int joinPolicy) {
        studyCircleMapper.updateJoinPolicy(circleId, joinPolicy);
    }

    @Override
    public boolean isMember(String circleId, Long userId) {
        return userId != null && studyCircleMapper.countMember(circleId, userId) > 0;
    }

    @Override
    public Set<String> findJoinedCircleIds(Long userId, List<String> circleIds) {
        if (userId == null || circleIds == null || circleIds.isEmpty()) {
            return Collections.emptySet();
        }
        return new HashSet<>(studyCircleMapper.selectJoinedCircleIds(userId, circleIds));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void joinCircle(String circleId, Long userId, int memberRole) {
        int inserted = studyCircleMapper.insertMemberIgnore(circleId, userId, memberRole);
        if (inserted > 0) {
            studyCircleMapper.adjustMemberCount(circleId, 1);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void leaveCircle(String circleId, Long userId) {
        int deleted = studyCircleMapper.deleteMember(circleId, userId);
        if (deleted > 0) {
            studyCircleMapper.adjustMemberCount(circleId, -1);
        }
    }

    @Override
    public void adjustTopicCount(String circleId, int delta) {
        studyCircleMapper.adjustTopicCount(circleId, delta);
    }

    @Override
    public Optional<CircleJoinRequest> findPendingRequest(String circleId, Long applicantId) {
        return Optional.ofNullable(studyCircleMapper.selectPendingRequest(circleId, applicantId));
    }

    @Override
    public Set<String> findPendingCircleIds(Long applicantId, List<String> circleIds) {
        if (applicantId == null || circleIds == null || circleIds.isEmpty()) {
            return Collections.emptySet();
        }
        return new HashSet<>(studyCircleMapper.selectPendingCircleIds(applicantId, circleIds));
    }

    @Override
    public Optional<CircleJoinRequest> findJoinRequestById(String reqId) {
        return Optional.ofNullable(studyCircleMapper.selectJoinRequestById(reqId));
    }

    @Override
    public Optional<CircleJoinRequest> findJoinRequestByIdForUpdate(String reqId) {
        return Optional.ofNullable(studyCircleMapper.selectJoinRequestByIdForUpdate(reqId));
    }

    @Override
    public List<CircleJoinRequest> listJoinRequests(String circleId, Integer status) {
        return studyCircleMapper.selectJoinRequests(circleId, status);
    }

    @Override
    public void insertJoinRequest(CircleJoinRequest request) {
        studyCircleMapper.insertJoinRequest(request);
    }

    @Override
    public void deletePendingJoinRequest(String circleId, Long applicantId) {
        studyCircleMapper.deletePendingJoinRequest(circleId, applicantId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int reviewJoinRequest(String reqId, int status, Long reviewerId, LocalDateTime reviewedAt,
                                 String reviewNote, boolean addMember) {
        CircleJoinRequest req = studyCircleMapper.selectJoinRequestById(reqId);
        if (req == null) {
            return 0;
        }
        int updated = studyCircleMapper.updateJoinRequestStatus(
                reqId, status, reviewerId, reviewNote == null ? "" : reviewNote, reviewedAt);
        if (updated > 0 && addMember && status == CircleJoinStatus.APPROVED.getCode()) {
            joinCircle(req.getCircleId(), req.getApplicantId(), CircleMemberRole.MEMBER.getCode());
        }
        return updated;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateAdminSettings(String circleId,
                                   Long expectedOwnerId, Integer expectedJoinPolicy,
                                   Integer expectedStatus, Boolean expectedRecommended,
                                   Long ownerId, Integer joinPolicy, Integer status, Boolean recommended) {
        int updated = studyCircleMapper.updateAdminSettings(circleId, expectedOwnerId, expectedJoinPolicy,
                expectedStatus, expectedRecommended, ownerId, joinPolicy, status, recommended);
        if (updated == 0) {
            return 0;
        }
        if (ownerId != null && !ownerId.equals(expectedOwnerId)) {
            studyCircleMapper.updateMemberRole(circleId, expectedOwnerId, CircleMemberRole.MEMBER.getCode());
            int inserted = studyCircleMapper.insertMemberIgnore(circleId, ownerId, CircleMemberRole.OWNER.getCode());
            if (inserted > 0) {
                studyCircleMapper.adjustMemberCount(circleId, 1);
            } else {
                studyCircleMapper.updateMemberRole(circleId, ownerId, CircleMemberRole.OWNER.getCode());
            }
        }
        return updated;
    }
}
