package com.studyhub.infra.mapper;

import com.studyhub.common.api.PageQuery;
import com.studyhub.domain.model.CircleJoinRequest;
import com.studyhub.domain.model.StudyCircle;
import com.studyhub.domain.model.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;
import java.util.Map;

@Mapper
public interface AdminMapper {

    Map<String, Object> selectDashboardCounts();

    long countAdminUsers(@Param("keyword") String keyword, @Param("roleCode") String roleCode,
                         @Param("status") Integer status);

    List<SysUser> selectAdminUsers(@Param("keyword") String keyword, @Param("roleCode") String roleCode,
                                   @Param("status") Integer status, @Param("offset") int offset,
                                   @Param("limit") int limit);

    List<Map<String, Object>> selectUserDocCounts(@Param("userIds") Collection<Long> userIds);

    List<Map<String, Object>> selectUserTopicCounts(@Param("userIds") Collection<Long> userIds);

    List<Map<String, Object>> selectRoleCodesByUserIds(@Param("userIds") Collection<Long> userIds);

    List<Map<String, Object>> selectAttachmentCounts(@Param("docIds") Collection<String> docIds);

    long countAdminCircles(@Param("keyword") String keyword, @Param("category") String category,
                           @Param("status") Integer status);

    List<StudyCircle> selectAdminCircles(@Param("keyword") String keyword, @Param("category") String category,
                                         @Param("status") Integer status, @Param("offset") int offset,
                                         @Param("limit") int limit);

    List<CircleJoinRequest> selectPendingJoinRequests(@Param("circleIds") Collection<String> circleIds);
}
