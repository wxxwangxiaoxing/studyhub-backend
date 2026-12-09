package com.studyhub.app.service.impl;

import com.studyhub.app.dto.admin.AdminCircleQuery;
import com.studyhub.app.dto.admin.AdminCircleVO;
import com.studyhub.app.dto.admin.AdminDocumentQuery;
import com.studyhub.app.dto.admin.AdminDocumentVO;
import com.studyhub.app.dto.admin.AdminJoinRequestVO;
import com.studyhub.app.dto.admin.AdminUserQuery;
import com.studyhub.app.dto.admin.AdminUserVO;
import com.studyhub.app.dto.admin.DashboardVO;
import com.studyhub.app.dto.admin.UpdateAdminCircleRequest;
import com.studyhub.app.dto.admin.UpdateDocumentStatusRequest;
import com.studyhub.app.dto.admin.UpdateUserStatusRequest;
import com.studyhub.app.dto.circle.CircleJoinRequestVO;
import com.studyhub.app.dto.circle.CreateCircleRequest;
import com.studyhub.app.dto.circle.ReviewJoinRequest;
import com.studyhub.app.dto.governance.ReportQueryRequest;
import com.studyhub.app.service.AdminService;
import com.studyhub.app.service.AiService;
import com.studyhub.app.service.AuditLogRecorder;
import com.studyhub.app.service.CircleService;
import com.studyhub.app.service.GovernanceService;
import com.studyhub.app.service.NotificationService;
import com.studyhub.app.service.PortalService;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.AdminConstants;
import com.studyhub.common.constant.NotificationConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.CircleJoinPolicy;
import com.studyhub.domain.enums.CircleStatus;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.domain.model.CircleJoinRequest;
import com.studyhub.domain.model.StudyCircle;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminServiceImpl implements AdminService {

    private final AdminQueryRepository adminQueryRepository;
    private final UserRepository userRepository;
    private final UserGrowthRepository userGrowthRepository;
    private final DocumentRepository documentRepository;
    private final CircleRepository circleRepository;
    private final CircleService circleService;
    private final GovernanceService governanceService;
    private final AiService aiService;
    private final PortalService portalService;
    private final NotificationService notificationService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final RoleRepository roleRepository;
    private final AuditLogRecorder auditLogRecorder;

    @Override
    public DashboardVO dashboard() {
        AdminQueryRepository.DashboardCounts counts = adminQueryRepository.dashboardCounts();
        ReportQueryRequest reportQuery = new ReportQueryRequest();
        reportQuery.setPage(1);
        reportQuery.setSize(5);
        PageQuery agentQuery = new PageQuery();
        agentQuery.setPage(1);
        agentQuery.setSize(5);
        return DashboardVO.builder()
                .totalUsers(counts.totalUsers())
                .totalDocuments(counts.totalDocuments())
                .publishedDocuments(counts.publishedDocuments())
                .pendingReports(counts.pendingReports())
                .activeCircles(counts.activeCircles())
                .pendingRagTasks(counts.pendingRagTasks())
                .deadRagTasks(counts.deadRagTasks())
                .recentReports(governanceService.listReports(reportQuery).getItems())
                .recentAgentRuns(aiService.listAgentLogs(agentQuery).getItems())
                .sourceStatus(portalService.listHotNewsSources())
                .build();
    }

    @Override
    public PageResult<AdminUserVO> listUsers(AdminUserQuery query) {
        UserStatus status = UserStatus.fromNameOrNull(query.getStatus());
        if (status == null && query.getStatus() != null && !query.getStatus().isBlank() && !"ALL".equalsIgnoreCase(query.getStatus())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的用户状态");
        }
        String role = normalizeRole(query.getRole());
        PageResult<SysUser> page = adminQueryRepository.pageUsers(query.getKeyword(), role,
                status == null ? null : status.getCode(), query);
        List<SysUser> users = page.getItems();
        if (users.isEmpty()) return PageResult.empty(query);
        List<Long> userIds = users.stream().map(SysUser::getId).toList();
        Map<Long, List<String>> roles = adminQueryRepository.roleCodesByUserIds(userIds);
        Map<Long, AdminQueryRepository.UserActivityCount> activity = adminQueryRepository.userActivityCounts(userIds);
        Map<Long, List<String>> badges = userGrowthRepository.listUserBadges(userIds).stream()
                .filter(b -> Boolean.TRUE.equals(b.getIsUnlocked()))
                .collect(Collectors.groupingBy(UserHonorBadge::getUserId,
                        Collectors.mapping(UserHonorBadge::getBadgeCode, Collectors.toList())));
        List<AdminUserVO> items = users.stream().map(user -> toUserVO(user,
                roles.getOrDefault(user.getId(), Collections.emptyList()),
                activity.getOrDefault(user.getId(), new AdminQueryRepository.UserActivityCount(0, 0)),
                badges.getOrDefault(user.getId(), Collections.emptyList()))).toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminUserVO updateUserStatus(AuthenticatedUser admin, Long userId,
                                        UpdateUserStatusRequest request, String clientIp) {
        if (admin.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.CONFLICT, "不能修改当前登录管理员的状态");
        }
        UserStatus next = UserStatus.fromNameOrNull(request.getStatus());
        if (next == null) throw new BizException(ErrorCode.BAD_REQUEST, "不支持的用户状态");
        LocalDateTime mutedUntil = request.getMutedUntil();
        if (next == UserStatus.MUTED) {
            if (mutedUntil != null && !mutedUntil.isAfter(LocalDateTime.now())) {
                throw new BizException(ErrorCode.BAD_REQUEST, "禁言截止时间必须晚于当前时间");
            }
        } else if (mutedUntil != null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "仅禁言状态可设置禁言截止时间");
        }
        List<Long> activeAdminIds = next == UserStatus.BANNED ? roleRepository.lockAdminUserIds() : List.of();
        SysUser user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "目标用户不存在"));
        if (next == UserStatus.BANNED && activeAdminIds.contains(userId) && activeAdminIds.size() <= 1) {
            throw new BizException(ErrorCode.CONFLICT, "系统必须至少保留一名有效管理员");
        }
        int oldStatus = user.getStatus();
        int updated = userRepository.updateStatusIfCurrent(userId, oldStatus, next.getCode(), mutedUntil, LocalDateTime.now());
        if (updated == 0) throw new BizException(ErrorCode.CONFLICT, "用户状态已变更，请刷新后重试");
        if (next == UserStatus.BANNED) {
            refreshTokenRepository.revokeAllByUserId(userId, LocalDateTime.now());
        }
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", UserStatus.fromCode(oldStatus).name());
        before.put("mutedUntil", user.getMutedUntil());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", next.name());
        after.put("mutedUntil", mutedUntil);
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_USER_STATUS, "USER:" + userId,
                before, after, request.getReason(), clientIp);
        user.setStatus(next.getCode());
        user.setMutedUntil(mutedUntil);
        return toUserVO(user, adminQueryRepository.roleCodesByUserIds(List.of(userId)).getOrDefault(userId, Collections.emptyList()),
                adminQueryRepository.userActivityCounts(List.of(userId)).getOrDefault(userId, new AdminQueryRepository.UserActivityCount(0, 0)),
                userGrowthRepository.listUserBadges(List.of(userId)).stream()
                        .filter(b -> Boolean.TRUE.equals(b.getIsUnlocked())).map(UserHonorBadge::getBadgeCode).toList());
    }

    @Override
    public PageResult<AdminDocumentVO> listDocuments(AdminDocumentQuery query) {
        DocStatus status = DocStatus.fromNameOrNull(query.getStatus());
        if (status == null && query.getStatus() != null && !query.getStatus().isBlank() && !"ALL".equalsIgnoreCase(query.getStatus())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的文档状态");
        }
        PageResult<StudyDocument> page = documentRepository.pageDocuments(normalizeCategory(query.getCategory()),
                query.getKeyword(), status == null ? null : status.getCode(), null, "updated_at", false, query);
        return toDocumentPage(page);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminDocumentVO updateDocumentStatus(AuthenticatedUser admin, String docId,
                                                UpdateDocumentStatusRequest request, String clientIp) {
        DocStatus next = DocStatus.fromNameOrNull(request.getStatus());
        if (next == null) throw new BizException(ErrorCode.BAD_REQUEST, "不支持的文档状态");
        StudyDocument doc = documentRepository.findByIdForUpdate(docId)
                .or(() -> next == DocStatus.TAKEN_DOWN
                        ? documentRepository.findIncludingTrashedForUpdate(docId) : java.util.Optional.empty())
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "文档不存在"));
        DocStatus previous = DocStatus.fromCode(doc.getStatus());
        int updated = documentRepository.updateStatusIfCurrent(docId, previous.getCode(), next.getCode());
        if (updated == 0) throw new BizException(ErrorCode.CONFLICT, "文档状态已变更，请刷新后重试");
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_DOCUMENT_STATUS, "DOCUMENT:" + docId,
                Map.of("status", previous.name()), Map.of("status", next.name()), request.getReason(), clientIp);
        if (next == DocStatus.TAKEN_DOWN) {
            notificationService.sendNotification(doc.getAuthorId(), admin.getUserId(), NotificationCategory.SYSTEM,
                    NotificationConstants.EVENT_SYSTEM_NOTICE, "你的文档《" + doc.getTitle() + "》已被下架",
                    request.getReason().trim(), "/docs/" + docId, null);
        }
        doc.setStatus(next.getCode());
        doc.setAiIndexed(false);
        doc.setUpdatedAt(LocalDateTime.now());
        return toDocumentVO(doc, userRepository.findById(doc.getAuthorId()).orElse(null),
                adminQueryRepository.attachmentCountsByDocIds(List.of(docId))
                        .getOrDefault(docId, new AdminQueryRepository.AttachmentCounts(0, 0)));
    }

    @Override
    public PageResult<AdminCircleVO> listCircles(AdminCircleQuery query) {
        CircleStatus status = parseCircleStatus(query.getStatus());
        PageResult<StudyCircle> page = adminQueryRepository.pageCircles(query.getKeyword(),
                normalizeCategory(query.getCategory()), status == null ? null : status.getCode(), query);
        List<StudyCircle> circles = page.getItems();
        if (circles.isEmpty()) return PageResult.empty(query);
        List<String> circleIds = circles.stream().map(StudyCircle::getId).toList();
        Set<Long> userIds = circles.stream().map(StudyCircle::getOwnerId).collect(Collectors.toSet());
        List<CircleJoinRequest> pending = adminQueryRepository.listPendingJoinRequests(circleIds);
        userIds.addAll(pending.stream().map(CircleJoinRequest::getApplicantId).toList());
        Map<Long, SysUser> users = userRepository.findByIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        Map<String, List<CircleJoinRequest>> pendingByCircle = pending.stream()
                .collect(Collectors.groupingBy(CircleJoinRequest::getCircleId));
        List<AdminCircleVO> items = circles.stream().map(circle -> toCircleVO(circle,
                users.get(circle.getOwnerId()), pendingByCircle.getOrDefault(circle.getId(), Collections.emptyList()), users)).toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminCircleVO createCircle(AuthenticatedUser admin, CreateCircleRequest request, String clientIp) {
        var created = circleService.createCircle(admin, request);
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_CIRCLE_SAVE, "CIRCLE:" + created.getId(),
                null, Map.of("name", created.getName(), "ownerId", created.getOwnerId(), "status", created.getStatus()),
                "创建圈子", clientIp);
        return toCircleVO(circleRepository.findById(created.getId()).orElseThrow(),
                userRepository.findById(created.getOwnerId()).orElse(null), Collections.emptyList(), Map.of());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminCircleVO updateCircle(AuthenticatedUser admin, String circleId,
                                      UpdateAdminCircleRequest request, String clientIp) {
        if (request.getOwnerId() == null && request.getJoinPolicy() == null && request.getStatus() == null && request.getRecommended() == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "至少指定一个需要更新的字段");
        }
        if (request.getOwnerId() != null && userRepository.findById(request.getOwnerId()).isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "新圈主不存在");
        }
        StudyCircle circle = circleRepository.findByIdForUpdate(circleId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "圈子不存在"));
        CircleJoinPolicy policy = request.getJoinPolicy() == null ? null : CircleJoinPolicy.fromNameOrNull(request.getJoinPolicy());
        if (policy == null && request.getJoinPolicy() != null) throw new BizException(ErrorCode.BAD_REQUEST, "不支持的入圈策略");
        CircleStatus status = parseCircleStatus(request.getStatus());
        int updated = circleRepository.updateAdminSettings(circleId, circle.getOwnerId(), circle.getJoinPolicy(),
                circle.getStatus(), circle.getRecommended(), request.getOwnerId(),
                policy == null ? null : policy.getCode(), status == null ? null : status.getCode(), request.getRecommended());
        if (updated == 0) throw new BizException(ErrorCode.CONFLICT, "圈子配置已变更，请刷新后重试");
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("ownerId", circle.getOwnerId());
        before.put("joinPolicy", CircleJoinPolicy.fromCode(circle.getJoinPolicy()).name());
        before.put("status", CircleStatus.fromCode(circle.getStatus()).name());
        before.put("recommended", circle.getRecommended());
        Map<String, Object> after = new LinkedHashMap<>(before);
        if (request.getOwnerId() != null) after.put("ownerId", request.getOwnerId());
        if (policy != null) after.put("joinPolicy", policy.name());
        if (status != null) after.put("status", status.name());
        if (request.getRecommended() != null) after.put("recommended", request.getRecommended());
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_CIRCLE_SAVE, "CIRCLE:" + circleId,
                before, after, null, clientIp);
        StudyCircle updatedCircle = circleRepository.findById(circleId).orElseThrow();
        return toCircleVO(updatedCircle, userRepository.findById(updatedCircle.getOwnerId()).orElse(null),
                Collections.emptyList(), Map.of());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CircleJoinRequestVO reviewJoinRequest(AuthenticatedUser admin, String circleId, String requestId,
                                                 ReviewJoinRequest request, String clientIp) {
        CircleJoinRequest before = circleRepository.findJoinRequestById(requestId).orElseThrow(
                () -> new BizException(ErrorCode.NOT_FOUND, "入圈申请不存在"));
        CircleJoinRequestVO reviewed = circleService.reviewJoinRequest(admin, circleId, requestId, request);
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_CIRCLE_JOIN_REVIEW,
                "CIRCLE:" + circleId + ":JOIN_REQUEST:" + requestId,
                Map.of("status", "PENDING"), Map.of("status", reviewed.getStatus(), "approved", request.getApproved()),
                request.getReviewNote(), clientIp);
        return reviewed;
    }

    private PageResult<AdminDocumentVO> toDocumentPage(PageResult<StudyDocument> page) {
        List<StudyDocument> docs = page.getItems();
        if (docs.isEmpty()) return PageResult.of(Collections.emptyList(), page.getTotal(), page.getPage(), page.getSize());
        List<Long> authorIds = docs.stream().map(StudyDocument::getAuthorId).distinct().toList();
        Map<Long, SysUser> authors = userRepository.findByIds(authorIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        List<String> docIds = docs.stream().map(StudyDocument::getId).toList();
        Map<String, AdminQueryRepository.AttachmentCounts> counts = adminQueryRepository.attachmentCountsByDocIds(docIds);
        List<AdminDocumentVO> items = docs.stream().map(doc -> toDocumentVO(doc, authors.get(doc.getAuthorId()),
                counts.getOrDefault(doc.getId(), new AdminQueryRepository.AttachmentCounts(0, 0)))).toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    private AdminDocumentVO toDocumentVO(StudyDocument doc, SysUser author, AdminQueryRepository.AttachmentCounts counts) {
        return AdminDocumentVO.builder().id(doc.getId()).title(doc.getTitle())
                .authorName(author == null ? "" : author.getDisplayName()).category(doc.getCategory())
                .status(DocStatus.fromCode(doc.getStatus()).name()).attachmentCount(counts.attachmentCount())
                .archiveCount(counts.archiveCount()).aiIndexed(Boolean.TRUE.equals(doc.getAiIndexed()))
                .viewCount(doc.getViewCount() == null ? 0 : doc.getViewCount()).updatedAt(doc.getUpdatedAt()).build();
    }

    private AdminUserVO toUserVO(SysUser user, List<String> roleCodes, AdminQueryRepository.UserActivityCount activity,
                                 List<String> badges) {
        List<String> cleanRoles = roleCodes.stream().filter(java.util.Objects::nonNull).distinct().toList();
        String primary = cleanRoles.contains(RolePolicy.ADMIN) ? RolePolicy.ADMIN
                : cleanRoles.contains(RolePolicy.AUTHOR) ? RolePolicy.AUTHOR : RolePolicy.MEMBER;
        return AdminUserVO.builder().id(user.getId()).username(user.getUsername()).displayName(user.getDisplayName())
                .email(user.getEmail()).avatar(user.getAvatar()).role(primary).roleCodes(cleanRoles)
                .status(UserStatus.fromCode(user.getStatus()).name()).mutedUntil(user.getMutedUntil())
                .docCount(activity.docCount()).topicCount(activity.topicCount()).badges(badges)
                .lastActiveAt(user.getLastLoginAt() != null ? user.getLastLoginAt()
                        : user.getCreatedAt() != null ? user.getCreatedAt() : user.getUpdatedAt()).build();
    }

    private AdminCircleVO toCircleVO(StudyCircle circle, SysUser owner, List<CircleJoinRequest> pending,
                                     Map<Long, SysUser> users) {
        List<AdminJoinRequestVO> requests = pending.stream().map(req -> AdminJoinRequestVO.builder()
                .id(req.getId()).applicantName(users.getOrDefault(req.getApplicantId(),
                        SysUser.builder().displayName("用户 #" + req.getApplicantId()).build()).getDisplayName())
                .reason(req.getReason()).appliedAt(req.getCreatedAt()).build()).toList();
        return AdminCircleVO.builder().id(circle.getId()).name(circle.getName()).category(circle.getCategory())
                .description(circle.getDescription()).ownerId(circle.getOwnerId())
                .ownerName(owner == null ? "" : owner.getDisplayName())
                .joinPolicy(CircleJoinPolicy.fromCode(circle.getJoinPolicy()).name())
                .status(CircleStatus.fromCode(circle.getStatus()).name())
                .memberCount(circle.getMemberCount() == null ? 0 : circle.getMemberCount())
                .topicCount(circle.getTopicCount() == null ? 0 : circle.getTopicCount())
                .recommended(Boolean.TRUE.equals(circle.getRecommended())).pendingRequests(requests).build();
    }

    private String normalizeRole(String role) {
        if (role == null || role.isBlank() || "ALL".equalsIgnoreCase(role)) return null;
        String normalized = role.trim().toUpperCase();
        if (!Set.of(RolePolicy.ADMIN, RolePolicy.AUTHOR, RolePolicy.MEMBER).contains(normalized)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的角色筛选");
        }
        return normalized;
    }

    private String normalizeCategory(String category) {
        return category == null || category.isBlank() || "ALL".equalsIgnoreCase(category) ? null : category.trim();
    }

    private CircleStatus parseCircleStatus(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) return null;
        try {
            return CircleStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的圈子状态");
        }
    }
}
