package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.CircleJoinRequest;
import com.studyhub.domain.model.StudyCircle;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.AdminQueryRepository;
import com.studyhub.infra.mapper.AdminMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class AdminQueryRepositoryImpl implements AdminQueryRepository {

    private final AdminMapper adminMapper;

    @Override
    public DashboardCounts dashboardCounts() {
        Map<String, Object> row = adminMapper.selectDashboardCounts();
        return new DashboardCounts(number(row, "totalUsers"), number(row, "totalDocuments"),
                number(row, "publishedDocuments"), number(row, "pendingReports"),
                number(row, "activeCircles"), number(row, "pendingRagTasks"), number(row, "deadRagTasks"));
    }

    @Override
    public PageResult<SysUser> pageUsers(String keyword, String roleCode, Integer status, PageQuery query) {
        String literal = escape(keyword);
        long total = adminMapper.countAdminUsers(literal, roleCode, status);
        if (total == 0) {
            return PageResult.empty(query);
        }
        return PageResult.of(adminMapper.selectAdminUsers(literal, roleCode, status,
                query.getOffset(), query.clampSize()), total, query);
    }

    @Override
    public Map<Long, UserActivityCount> userActivityCounts(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) return Map.of();
        Map<Long, Long> docs = countsById(adminMapper.selectUserDocCounts(userIds), "docCount");
        Map<Long, Long> topics = countsById(adminMapper.selectUserTopicCounts(userIds), "topicCount");
        Map<Long, UserActivityCount> result = new HashMap<>();
        docs.keySet().forEach(id -> result.put(id, new UserActivityCount(docs.get(id), topics.getOrDefault(id, 0L))));
        topics.keySet().forEach(id -> result.putIfAbsent(id, new UserActivityCount(0L, topics.get(id))));
        return result;
    }

    @Override
    public Map<Long, List<String>> roleCodesByUserIds(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) return Map.of();
        Map<Long, List<String>> result = new HashMap<>();
        for (Map<String, Object> row : adminMapper.selectRoleCodesByUserIds(userIds)) {
            Long userId = number(row, "userId");
            result.computeIfAbsent(userId, ignored -> new ArrayList<>()).add(String.valueOf(value(row, "roleCode")));
        }
        return result;
    }

    @Override
    public Map<String, AttachmentCounts> attachmentCountsByDocIds(Collection<String> docIds) {
        if (docIds == null || docIds.isEmpty()) return Map.of();
        Map<String, AttachmentCounts> result = new HashMap<>();
        for (Map<String, Object> row : adminMapper.selectAttachmentCounts(docIds)) {
            result.put(String.valueOf(value(row, "docId")), new AttachmentCounts(
                    number(row, "attachmentCount"), number(row, "archiveCount")));
        }
        return result;
    }

    @Override
    public PageResult<StudyCircle> pageCircles(String keyword, String category, Integer status, PageQuery query) {
        String literal = escape(keyword);
        long total = adminMapper.countAdminCircles(literal, category, status);
        if (total == 0) return PageResult.empty(query);
        return PageResult.of(adminMapper.selectAdminCircles(literal, category, status,
                query.getOffset(), query.clampSize()), total, query);
    }

    @Override
    public List<CircleJoinRequest> listPendingJoinRequests(Collection<String> circleIds) {
        return circleIds == null || circleIds.isEmpty()
                ? Collections.emptyList() : adminMapper.selectPendingJoinRequests(circleIds);
    }

    private Map<Long, Long> countsById(List<Map<String, Object>> rows, String countKey) {
        Map<Long, Long> result = new HashMap<>();
        rows.forEach(row -> result.put(number(row, "userId"), number(row, countKey)));
        return result;
    }

    private long number(Map<String, Object> row, String key) {
        Object value = value(row, key);
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private Object value(Map<String, Object> row, String key) {
        Object direct = row.get(key);
        if (direct != null) return direct;
        return row.entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(key))
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    private String escape(String keyword) {
        return keyword == null ? null : keyword.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
