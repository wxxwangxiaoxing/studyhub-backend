package com.studyhub.app.service;

import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.GovernanceConstants;

import com.studyhub.app.dto.governance.AnnouncementVO;
import com.studyhub.app.dto.governance.ReportVO;
import com.studyhub.app.dto.governance.ResolveReportRequest;
import com.studyhub.app.dto.governance.SaveAnnouncementRequest;
import com.studyhub.app.dto.governance.SubmitReportRequest;
import com.studyhub.app.service.impl.GovernanceServiceImpl;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.enums.ReportStatus;
import com.studyhub.domain.enums.ReportTargetType;
import com.studyhub.domain.model.ContentReport;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.model.SysAnnouncement;
import com.studyhub.domain.model.SysAuditLog;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.AnnouncementRepository;
import com.studyhub.domain.port.AuditLogRepository;
import com.studyhub.app.service.TopicService;
import com.studyhub.domain.port.CommentRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.ReportRepository;
import com.studyhub.domain.port.TopicRepository;
import com.studyhub.domain.port.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GovernanceServiceTest {

    @Mock
    private ReportRepository reportRepository;
    @Mock
    private AnnouncementRepository announcementRepository;
    @Mock
    private AuditLogRepository auditLogRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private TopicRepository topicRepository;
    @Mock
    private TopicService topicService;
    @Mock
    private CommentRepository commentRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NotificationService notificationService;

    private GovernanceService governanceService;

    @BeforeEach
    void setUp() {
        governanceService = new GovernanceServiceImpl(
                reportRepository,
                announcementRepository,
                auditLogRepository,
                documentRepository,
                topicRepository,
                topicService,
                commentRepository,
                userRepository,
                notificationService
        );
    }

    @Test
    void submitReportCapturesDocumentSnapshot() {
        StudyDocument doc = StudyDocument.builder()
                .id("doc-1")
                .title("违规文档")
                .summary("摘要快照")
                .build();
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(doc));
        when(userRepository.findById(102L)).thenReturn(Optional.of(SysUser.builder().id(102L).displayName("陈小墨").build()));

        SubmitReportRequest req = new SubmitReportRequest();
        req.setTargetType("DOCUMENT");
        req.setTargetId("doc-1");
        req.setReason("广告引流");
        req.setDetail("包含外链广告");

        ReportVO vo = governanceService.submitReport(102L, req);

        assertEquals("PENDING", vo.getStatus());
        assertEquals("违规文档", vo.getTargetTitle());
        verify(reportRepository).insert(any(ContentReport.class));
    }

    @Test
    void resolveReportWithTakeDownUpdatesDocAndWritesAuditLog() {
        ContentReport report = ContentReport.builder()
                .id("rpt-1")
                .reporterId(102L)
                .targetType(ReportTargetType.DOCUMENT.getCode())
                .targetId("doc-1")
                .targetTitle("违规文档")
                .status(ReportStatus.PENDING.getCode())
                .build();
        StudyDocument doc = StudyDocument.builder()
                .id("doc-1")
                .authorId(101L)
                .title("违规文档")
                .build();

        when(reportRepository.findById("rpt-1")).thenReturn(Optional.of(report));
        when(reportRepository.resolve(eq("rpt-1"), eq(ReportStatus.RESOLVED.getCode()), eq(1L), eq("核实违规，已下架"), any()))
                .thenReturn(1);
        when(documentRepository.findIncludingTrashedForUpdate("doc-1")).thenReturn(Optional.of(doc));
        when(userRepository.findById(102L)).thenReturn(Optional.of(SysUser.builder().id(102L).displayName("陈小墨").build()));

        AuthenticatedUser admin = new TestAuthenticatedUser(1L, "admin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.ADMIN), List.of());
        ResolveReportRequest req = new ResolveReportRequest();
        req.setAction(GovernanceConstants.REPORT_ACTION_TAKEDOWN);
        req.setResolutionNote("核实违规，已下架");

        ReportVO vo = governanceService.resolveReport(admin, "rpt-1", req, "127.0.0.1");

        assertEquals("RESOLVED", vo.getStatus());
        verify(reportRepository).resolve(eq("rpt-1"), eq(ReportStatus.RESOLVED.getCode()), eq(1L), eq("核实违规，已下架"), any());
        verify(documentRepository).updateStatus("doc-1", DocStatus.TAKEN_DOWN.getCode());
        verify(notificationService).sendNotification(eq(101L), eq(1L), eq(NotificationCategory.SYSTEM), any(), any(), any(), any(), any());
        verify(auditLogRepository).insert(any(SysAuditLog.class));
    }

    @Test
    void createAnnouncementWritesAuditLog() {
        AuthenticatedUser admin = new TestAuthenticatedUser(1L, "admin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.ADMIN), List.of());
        SaveAnnouncementRequest req = new SaveAnnouncementRequest();
        req.setBadge("维护通知");
        req.setContent("今晚 23:00 例行维护");
        req.setIsActive(true);

        AnnouncementVO vo = governanceService.createAnnouncement(admin, req, "127.0.0.1");

        assertEquals("维护通知", vo.getBadge());
        assertTrue(vo.getIsActive());
        verify(announcementRepository).insert(any(SysAnnouncement.class));
        verify(auditLogRepository).insert(any(SysAuditLog.class));
    }
}
