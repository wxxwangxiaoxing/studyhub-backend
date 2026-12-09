package com.studyhub.app.service;

import com.studyhub.app.dto.admin.AdminDocumentVO;
import com.studyhub.app.dto.admin.AdminUserQuery;
import com.studyhub.app.dto.admin.AdminUserVO;
import com.studyhub.app.dto.admin.DashboardVO;
import com.studyhub.app.dto.admin.UpdateDocumentStatusRequest;
import com.studyhub.app.dto.admin.UpdateUserStatusRequest;
import com.studyhub.app.dto.ai.HotNewsAgentLogVO;
import com.studyhub.app.dto.governance.ReportQueryRequest;
import com.studyhub.app.dto.governance.ReportVO;
import com.studyhub.app.dto.portal.HotNewsSourceVO;
import com.studyhub.app.service.impl.AdminServiceImpl;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.AdminConstants;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.model.UserHonorBadge;
import com.studyhub.domain.port.AdminQueryRepository;
import com.studyhub.domain.port.CircleRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.RefreshTokenRepository;
import com.studyhub.domain.port.RoleRepository;
import com.studyhub.domain.port.UserGrowthRepository;
import com.studyhub.domain.port.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock private AdminQueryRepository adminQueryRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserGrowthRepository userGrowthRepository;
    @Mock private DocumentRepository documentRepository;
    @Mock private CircleRepository circleRepository;
    @Mock private CircleService circleService;
    @Mock private GovernanceService governanceService;
    @Mock private AiService aiService;
    @Mock private PortalService portalService;
    @Mock private NotificationService notificationService;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private AuditLogRecorder auditLogRecorder;

    private AdminService adminService;
    private final TestAuthenticatedUser admin = new TestAuthenticatedUser(1L, "admin", "jti",
            Instant.now().plusSeconds(60), List.of(RolePolicy.ADMIN), List.of());

    @BeforeEach
    void setUp() {
        adminService = new AdminServiceImpl(adminQueryRepository, userRepository, userGrowthRepository,
                documentRepository, circleRepository, circleService, governanceService, aiService,
                portalService, notificationService, refreshTokenRepository, roleRepository, auditLogRecorder);
    }

    @Test
    void dashboardAggregatesCountsAndRecentActivity() {
        when(adminQueryRepository.dashboardCounts()).thenReturn(new AdminQueryRepository.DashboardCounts(10, 20, 15, 2, 3, 4, 1));
        when(governanceService.listReports(any())).thenReturn(PageResult.of(
                List.of(ReportVO.builder().id("rpt-1").status("PENDING").build()), 1, 1, 5));
        when(aiService.listAgentLogs(any())).thenReturn(PageResult.of(
                List.of(HotNewsAgentLogVO.builder().id("agt-1").status("SUCCESS").build()), 1, 1, 5));
        when(portalService.listHotNewsSources()).thenReturn(List.of(HotNewsSourceVO.builder().sourceKey("GITHUB").build()));

        DashboardVO result = adminService.dashboard();

        assertEquals(10, result.getTotalUsers());
        assertEquals(4, result.getPendingRagTasks());
        assertEquals("rpt-1", result.getRecentReports().get(0).getId());
        assertEquals("GITHUB", result.getSourceStatus().get(0).getSourceKey());
    }

    @Test
    void listUsersSeparatesPrimaryRoleAndRoleCodes() {
        AdminUserQuery query = new AdminUserQuery();
        query.setPage(1);
        query.setSize(10);
        SysUser user = SysUser.builder().id(2L).username("chen").displayName("陈小墨").status(UserStatus.ACTIVE.getCode()).build();
        when(adminQueryRepository.pageUsers(null, null, null, query)).thenReturn(PageResult.of(List.of(user), 1, query));
        when(adminQueryRepository.roleCodesByUserIds(List.of(2L))).thenReturn(Map.of(2L, List.of(RolePolicy.MEMBER, RolePolicy.AUTHOR)));
        when(adminQueryRepository.userActivityCounts(List.of(2L))).thenReturn(Map.of(2L, new AdminQueryRepository.UserActivityCount(3, 2)));
        when(userGrowthRepository.listUserBadges(List.of(2L))).thenReturn(List.of(
                UserHonorBadge.builder().userId(2L).badgeCode("FIRST").isUnlocked(true).build()));

        AdminUserVO result = adminService.listUsers(query).getItems().get(0);

        assertEquals(RolePolicy.AUTHOR, result.getRole());
        assertEquals(List.of(RolePolicy.MEMBER, RolePolicy.AUTHOR), result.getRoleCodes());
        assertEquals(3, result.getDocCount());
        assertEquals(List.of("FIRST"), result.getBadges());
    }

    @Test
    void updateUserStatusUsesConditionalUpdateAndAudit() {
        SysUser user = SysUser.builder().id(2L).username("chen").status(UserStatus.ACTIVE.getCode()).build();
        when(userRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(user));
        when(userRepository.updateStatusIfCurrent(eq(2L), eq(UserStatus.ACTIVE.getCode()), eq(UserStatus.MUTED.getCode()), any(), any()))
                .thenReturn(1);
        when(adminQueryRepository.roleCodesByUserIds(List.of(2L))).thenReturn(Map.of(2L, List.of(RolePolicy.MEMBER)));
        when(adminQueryRepository.userActivityCounts(List.of(2L))).thenReturn(Map.of());
        when(userGrowthRepository.listUserBadges(List.of(2L))).thenReturn(List.of());
        UpdateUserStatusRequest request = new UpdateUserStatusRequest();
        request.setStatus("MUTED");
        request.setMutedUntil(LocalDateTime.now().plusDays(1));
        request.setReason("反复发布广告");

        AdminUserVO result = adminService.updateUserStatus(admin, 2L, request, "127.0.0.1");

        assertEquals("MUTED", result.getStatus());
        verify(auditLogRecorder).record(eq(1L), eq(AdminConstants.ACTION_USER_STATUS), eq("USER:2"),
                any(), any(), eq("反复发布广告"), eq("127.0.0.1"));
    }

    @Test
    void updateDocumentStatusUsesConditionalUpdateAndNotification() {
        StudyDocument doc = StudyDocument.builder().id("doc-1").authorId(2L).title("违规文档")
                .status(DocStatus.PUBLISHED.getCode()).viewCount(10).build();
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(doc));
        when(documentRepository.updateStatusIfCurrent("doc-1", DocStatus.PUBLISHED.getCode(), DocStatus.TAKEN_DOWN.getCode()))
                .thenReturn(1);
        when(adminQueryRepository.attachmentCountsByDocIds(List.of("doc-1"))).thenReturn(Map.of());
        when(userRepository.findById(2L)).thenReturn(Optional.of(SysUser.builder().id(2L).displayName("陈小墨").build()));
        UpdateDocumentStatusRequest request = new UpdateDocumentStatusRequest();
        request.setStatus("TAKEN_DOWN");
        request.setReason("核实违规");

        AdminDocumentVO result = adminService.updateDocumentStatus(admin, "doc-1", request, "127.0.0.1");

        assertEquals("TAKEN_DOWN", result.getStatus());
        assertEquals("陈小墨", result.getAuthorName());
        verify(notificationService).sendNotification(eq(2L), eq(1L), any(), any(), any(), eq("核实违规"), any(), any());
        verify(auditLogRecorder).record(eq(1L), eq(AdminConstants.ACTION_DOCUMENT_STATUS), eq("DOCUMENT:doc-1"),
                any(), any(), eq("核实违规"), eq("127.0.0.1"));
    }
}
