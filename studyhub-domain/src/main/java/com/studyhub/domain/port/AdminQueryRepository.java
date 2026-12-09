package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.CircleJoinRequest;
import com.studyhub.domain.model.StudyCircle;
import com.studyhub.domain.model.SysUser;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 管理端只读聚合查询端口，隔离跨表统计与业务写操作。
 */
public interface AdminQueryRepository {

    DashboardCounts dashboardCounts();

    PageResult<SysUser> pageUsers(String keyword, String roleCode, Integer status, PageQuery query);

    Map<Long, UserActivityCount> userActivityCounts(Collection<Long> userIds);

    Map<Long, List<String>> roleCodesByUserIds(Collection<Long> userIds);

    Map<String, AttachmentCounts> attachmentCountsByDocIds(Collection<String> docIds);

    PageResult<StudyCircle> pageCircles(String keyword, String category, Integer status, PageQuery query);

    List<CircleJoinRequest> listPendingJoinRequests(Collection<String> circleIds);

    record DashboardCounts(long totalUsers, long totalDocuments, long publishedDocuments,
                           long pendingReports, long activeCircles, long pendingRagTasks, long deadRagTasks) {
    }

    record UserActivityCount(long docCount, long topicCount) {
    }

    record AttachmentCounts(long attachmentCount, long archiveCount) {
    }
}
