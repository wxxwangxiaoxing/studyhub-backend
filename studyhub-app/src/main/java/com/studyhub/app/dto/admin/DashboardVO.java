package com.studyhub.app.dto.admin;

import com.studyhub.app.dto.ai.HotNewsAgentLogVO;
import com.studyhub.app.dto.governance.ReportVO;
import com.studyhub.app.dto.portal.HotNewsSourceVO;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class DashboardVO {
    private long totalUsers;
    private long totalDocuments;
    private long publishedDocuments;
    private long pendingReports;
    private long activeCircles;
    private long pendingRagTasks;
    private long deadRagTasks;
    private List<ReportVO> recentReports;
    private List<HotNewsAgentLogVO> recentAgentRuns;
    private List<HotNewsSourceVO> sourceStatus;
}
