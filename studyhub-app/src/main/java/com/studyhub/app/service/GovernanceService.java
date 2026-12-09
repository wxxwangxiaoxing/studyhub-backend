package com.studyhub.app.service;

import com.studyhub.app.dto.admin.AdminAnnouncementQuery;
import com.studyhub.app.dto.governance.AnnouncementVO;
import com.studyhub.app.dto.governance.AuditLogQueryRequest;
import com.studyhub.app.dto.governance.AuditLogVO;
import com.studyhub.app.dto.governance.ReportQueryRequest;
import com.studyhub.app.dto.governance.ReportVO;
import com.studyhub.app.dto.governance.ResolveReportRequest;
import com.studyhub.app.dto.governance.SaveAnnouncementRequest;
import com.studyhub.app.dto.governance.SubmitReportRequest;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;

import java.util.List;

public interface GovernanceService {
    ReportVO submitReport(Long reporterId, SubmitReportRequest request);
    List<AnnouncementVO> listActiveAnnouncements();
    PageResult<ReportVO> listReports(ReportQueryRequest query);
    ReportVO resolveReport(AuthenticatedUser admin, String reportId, ResolveReportRequest request, String clientIp);
    PageResult<AnnouncementVO> listAllAnnouncements(AdminAnnouncementQuery query);
    AnnouncementVO createAnnouncement(AuthenticatedUser admin, SaveAnnouncementRequest request, String clientIp);
    AnnouncementVO updateAnnouncement(AuthenticatedUser admin, Long id, SaveAnnouncementRequest request, String clientIp);
    PageResult<AuditLogVO> listAuditLogs(AuditLogQueryRequest query);
}
