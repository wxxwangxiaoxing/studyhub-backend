package com.studyhub.app.controller;

import com.studyhub.app.dto.governance.AnnouncementVO;
import com.studyhub.app.dto.governance.ReportVO;
import com.studyhub.app.dto.governance.SubmitReportRequest;
import com.studyhub.app.service.GovernanceService;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 前台内容举报与全站公告查询接口。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReportController {

    private final GovernanceService governanceService;

    @PostMapping("/reports")
    public Result<ReportVO> submitReport(@AuthenticationPrincipal AuthenticatedUser principal,
                                         @Valid @RequestBody SubmitReportRequest request) {
        return Result.ok(governanceService.submitReport(principal.getUserId(), request));
    }

    @GetMapping("/announcements/active")
    public Result<List<AnnouncementVO>> listActiveAnnouncements() {
        return Result.ok(governanceService.listActiveAnnouncements());
    }
}
