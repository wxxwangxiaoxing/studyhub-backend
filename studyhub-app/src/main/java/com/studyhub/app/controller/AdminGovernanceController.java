package com.studyhub.app.controller;

import com.studyhub.app.dto.admin.AdminAnnouncementQuery;
import com.studyhub.app.dto.governance.AnnouncementVO;
import com.studyhub.app.dto.governance.AuditLogQueryRequest;
import com.studyhub.app.dto.governance.AuditLogVO;
import com.studyhub.app.dto.governance.ReportQueryRequest;
import com.studyhub.app.dto.governance.ReportVO;
import com.studyhub.app.dto.governance.ResolveReportRequest;
import com.studyhub.app.dto.governance.SaveAnnouncementRequest;
import com.studyhub.app.util.HttpServletRequestUtils;
import com.studyhub.app.service.GovernanceService;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端举报审核、全站公告与安全审计接口（管理员专用）。
 */
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize(RolePolicy.HAS_ADMIN)
@RequiredArgsConstructor
public class AdminGovernanceController {

    private final GovernanceService governanceService;

    @GetMapping("/reports")
    public Result<PageResult<ReportVO>> listReports(ReportQueryRequest query) {
        return Result.ok(governanceService.listReports(query));
    }

    @PostMapping("/reports/{reportId}/resolve")
    public Result<ReportVO> resolveReport(@AuthenticationPrincipal AuthenticatedUser admin,
                                          @PathVariable String reportId,
                                          @Valid @RequestBody ResolveReportRequest request,
                                          HttpServletRequest httpRequest) {
        return Result.ok(governanceService.resolveReport(admin, reportId, request, HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @GetMapping("/announcements")
    public Result<PageResult<AnnouncementVO>> listAllAnnouncements(AdminAnnouncementQuery query) {
        return Result.ok(governanceService.listAllAnnouncements(query));
    }

    @PostMapping("/announcements")
    public Result<AnnouncementVO> createAnnouncement(@AuthenticationPrincipal AuthenticatedUser admin,
                                                     @Valid @RequestBody SaveAnnouncementRequest request,
                                                     HttpServletRequest httpRequest) {
        return Result.ok(governanceService.createAnnouncement(admin, request, HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @PutMapping("/announcements/{id}")
    public Result<AnnouncementVO> updateAnnouncement(@AuthenticationPrincipal AuthenticatedUser admin,
                                                     @PathVariable Long id,
                                                     @Valid @RequestBody SaveAnnouncementRequest request,
                                                     HttpServletRequest httpRequest) {
        return Result.ok(governanceService.updateAnnouncement(admin, id, request, HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @GetMapping("/audit-logs")
    public Result<PageResult<AuditLogVO>> listAuditLogs(AuditLogQueryRequest query) {
        return Result.ok(governanceService.listAuditLogs(query));
    }

}
