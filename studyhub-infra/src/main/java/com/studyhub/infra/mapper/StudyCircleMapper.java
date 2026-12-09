package com.studyhub.infra.mapper;

import com.studyhub.domain.model.CircleJoinRequest;
import com.studyhub.domain.model.StudyCircle;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface StudyCircleMapper {

    long countCircles(@Param("category") String category,
                      @Param("recommended") Boolean recommended,
                      @Param("joinedUserId") Long joinedUserId);

    List<StudyCircle> selectCircles(@Param("category") String category,
                                    @Param("recommended") Boolean recommended,
                                    @Param("joinedUserId") Long joinedUserId,
                                    @Param("offset") int offset,
                                    @Param("limit") int limit);

    StudyCircle selectById(@Param("id") String id);

    StudyCircle selectByIdForUpdate(@Param("id") String id);

    List<StudyCircle> selectByIds(@Param("ids") Collection<String> ids);

    void insertCircle(StudyCircle circle);

    void updateJoinPolicy(@Param("circleId") String circleId, @Param("joinPolicy") int joinPolicy);

    void adjustMemberCount(@Param("circleId") String circleId, @Param("delta") int delta);

    void adjustTopicCount(@Param("circleId") String circleId, @Param("delta") int delta);

    int countMember(@Param("circleId") String circleId, @Param("userId") Long userId);

    List<String> selectJoinedCircleIds(@Param("userId") Long userId, @Param("circleIds") List<String> circleIds);

    int insertMemberIgnore(@Param("circleId") String circleId,
                           @Param("userId") Long userId,
                           @Param("role") int role);

    int deleteMember(@Param("circleId") String circleId, @Param("userId") Long userId);

    CircleJoinRequest selectPendingRequest(@Param("circleId") String circleId, @Param("applicantId") Long applicantId);

    List<String> selectPendingCircleIds(@Param("applicantId") Long applicantId,
                                        @Param("circleIds") List<String> circleIds);

    CircleJoinRequest selectJoinRequestById(@Param("id") String id);

    CircleJoinRequest selectJoinRequestByIdForUpdate(@Param("id") String id);

    List<CircleJoinRequest> selectJoinRequests(@Param("circleId") String circleId, @Param("status") Integer status);

    void insertJoinRequest(CircleJoinRequest request);

    int deletePendingJoinRequest(@Param("circleId") String circleId, @Param("applicantId") Long applicantId);

    int updateJoinRequestStatus(@Param("id") String id,
                                @Param("status") int status,
                                @Param("reviewerId") Long reviewerId,
                                @Param("reviewNote") String reviewNote,
                                @Param("reviewedAt") LocalDateTime reviewedAt);

    int updateAdminSettings(@Param("circleId") String circleId,
                            @Param("expectedOwnerId") Long expectedOwnerId,
                            @Param("expectedJoinPolicy") Integer expectedJoinPolicy,
                            @Param("expectedStatus") Integer expectedStatus,
                            @Param("expectedRecommended") Boolean expectedRecommended,
                            @Param("ownerId") Long ownerId,
                            @Param("joinPolicy") Integer joinPolicy,
                            @Param("status") Integer status,
                            @Param("recommended") Boolean recommended);

    int updateMemberRole(@Param("circleId") String circleId, @Param("userId") Long userId,
                         @Param("role") int role);
}
