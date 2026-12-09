package com.studyhub.app.service.impl;

import com.studyhub.app.dto.admin.AdminAnnouncementQuery;
import com.studyhub.app.dto.governance.AnnouncementVO;
import com.studyhub.app.dto.governance.AuditLogQueryRequest;
import com.studyhub.app.dto.governance.AuditLogVO;
import com.studyhub.app.dto.governance.ReportQueryRequest;
import com.studyhub.app.dto.governance.ReportVO;
import com.studyhub.app.dto.governance.ResolveReportRequest;
import com.studyhub.app.dto.governance.SaveAnnouncementRequest;
import com.studyhub.app.dto.governance.SubmitReportRequest;
import com.studyhub.app.service.GovernanceService;
import com.studyhub.app.service.NotificationService;
import com.studyhub.app.util.UrlPolicy;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.constant.GovernanceConstants;
import com.studyhub.common.constant.NotificationConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.CommentTargetType;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.enums.ReportStatus;
import com.studyhub.domain.enums.ReportTargetType;
import com.studyhub.domain.model.CircleTopic;
import com.studyhub.domain.model.ContentComment;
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
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GovernanceServiceImpl implements GovernanceService {

    private final ReportRepository reportRepository;
    private final AnnouncementRepository announcementRepository;
    private final AuditLogRepository auditLogRepository;
    private final DocumentRepository documentRepository;
    private final TopicRepository topicRepository;
    private final TopicService topicService;
    private final CommentRepository commentRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReportVO submitReport(Long reporterId, SubmitReportRequest request) {
        ReportTargetType targetType = ReportTargetType.fromNameOrNull(request.getTargetType());
        if (targetType == null) throw new BizException(ErrorCode.BAD_REQUEST, GovernanceConstants.MSG_INVALID_TARGET_TYPE);
        String targetId = request.getTargetId().trim();
        TargetSnapshot snapshot = resolveTargetSnapshot(targetType, targetId);
        ContentReport report = ContentReport.builder()
                .id("rpt-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14))
                .reporterId(reporterId).targetType(targetType.getCode()).targetId(targetId)
                .targetTitle(snapshot.title()).reason(request.getReason().trim())
                .detail(request.getDetail() == null ? "" : request.getDetail().trim()).snapshot(snapshot.preview())
                .status(ReportStatus.PENDING.getCode()).createdAt(LocalDateTime.now()).build();
        try {
            reportRepository.insert(report);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.CONFLICT, "你已举报过该内容，请勿重复举报");
        }
        return toReportVO(report, userRepository.findById(reporterId).orElse(null));
    }

    @Override
    public List<AnnouncementVO> listActiveAnnouncements() {
        return announcementRepository.listActive().stream().map(this::toAnnouncementVO).toList();
    }

    @Override
    public PageResult<ReportVO> listReports(ReportQueryRequest query) {
        ReportStatus status = ReportStatus.fromNameOrNull(query.getStatus());
        ReportTargetType targetType = ReportTargetType.fromNameOrNull(query.getTargetType());
        if (status == null && query.getStatus() != null && !query.getStatus().isBlank() && !"ALL".equalsIgnoreCase(query.getStatus())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的举报状态");
        }
        if (targetType == null && query.getTargetType() != null && !query.getTargetType().isBlank() && !"ALL".equalsIgnoreCase(query.getTargetType())) {
            throw new BizException(ErrorCode.BAD_REQUEST, GovernanceConstants.MSG_INVALID_TARGET_TYPE);
        }
        PageResult<ContentReport> page = reportRepository.pageReports(
                status == null ? null : status.getCode(), targetType == null ? null : targetType.getCode(), query);
        List<ContentReport> records = page.getItems();
        if (records.isEmpty()) return PageResult.empty(query);
        Set<Long> reporterIds = records.stream().map(ContentReport::getReporterId).collect(Collectors.toSet());
        Map<Long, SysUser> reporters = userRepository.findByIds(reporterIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        List<ReportVO> items = records.stream().map(r -> toReportVO(r, reporters.get(r.getReporterId()))).toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReportVO resolveReport(AuthenticatedUser admin, String reportId,
                                  ResolveReportRequest request, String clientIp) {
        ContentReport report = reportRepository.findById(reportId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, GovernanceConstants.MSG_REPORT_NOT_FOUND));
        if (!Integer.valueOf(ReportStatus.PENDING.getCode()).equals(report.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, GovernanceConstants.MSG_REPORT_ALREADY_HANDLED);
        }
        String action = request.getAction().trim().toUpperCase();
        ReportStatus nextStatus = GovernanceConstants.REPORT_ACTION_IGNORE.equals(action)
                ? ReportStatus.IGNORED : ReportStatus.RESOLVED;
        if (!GovernanceConstants.REPORT_ACTION_IGNORE.equals(action)
                && !GovernanceConstants.REPORT_ACTION_TAKEDOWN.equals(action)
                && !GovernanceConstants.REPORT_ACTION_WARN.equals(action)) {
            throw new BizException(ErrorCode.BAD_REQUEST, GovernanceConstants.MSG_INVALID_REPORT_ACTION);
        }
        String note = request.getResolutionNote().trim();
        LocalDateTime now = LocalDateTime.now();
        int updated = reportRepository.resolve(reportId, nextStatus.getCode(), admin.getUserId(), note, now);
        if (updated == 0) throw new BizException(ErrorCode.CONFLICT, GovernanceConstants.MSG_REPORT_ALREADY_HANDLED);

        ReportTargetType targetType = ReportTargetType.fromCode(report.getTargetType());
        if (GovernanceConstants.REPORT_ACTION_TAKEDOWN.equals(action)) {
            takeDownTargetContent(targetType, report.getTargetId(), admin.getUserId());
        } else if (GovernanceConstants.REPORT_ACTION_WARN.equals(action)) {
            findTargetAuthor(targetType, report.getTargetId()).ifPresent(author ->
                    notificationService.sendNotification(author.getId(), admin.getUserId(), NotificationCategory.SYSTEM,
                            NotificationConstants.EVENT_SYSTEM_NOTICE, "你发布的内容收到违规警告",
                            note, targetRoute(targetType, report.getTargetId()), null));
        } else {
            notificationService.sendNotification(report.getReporterId(), admin.getUserId(), NotificationCategory.SYSTEM,
                    NotificationConstants.EVENT_SYSTEM_NOTICE, "你的举报已处理", "该举报未被采纳：" + note,
                    "/notifications", null);
        }
        writeAuditLog(admin.getUserId(),
                nextStatus == ReportStatus.RESOLVED ? GovernanceConstants.ACTION_REPORT_RESOLVE : GovernanceConstants.ACTION_REPORT_IGNORE,
                targetType.name() + ":" + report.getTargetId(),
                "report=" + reportId + ", action=" + action + ", before=PENDING, after=" + nextStatus + ", note=" + note,
                clientIp);
        report.setStatus(nextStatus.getCode());
        report.setResolverId(admin.getUserId());
        report.setResolutionNote(note);
        report.setResolvedAt(now);
        return toReportVO(report, userRepository.findById(report.getReporterId()).orElse(null));
    }

    @Override
    public PageResult<AnnouncementVO> listAllAnnouncements(AdminAnnouncementQuery query) {
        PageResult<SysAnnouncement> page = announcementRepository.pageAll(query.getKeyword(), query);
        List<AnnouncementVO> items = page.getItems().stream().map(this::toAnnouncementVO).toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AnnouncementVO createAnnouncement(AuthenticatedUser admin, SaveAnnouncementRequest request, String clientIp) {
        LocalDateTime now = LocalDateTime.now();
        boolean active = request.getIsActive() == null || request.getIsActive();
        if (active) {
            announcementRepository.lockActive();
            announcementRepository.deactivateOthers(null, admin.getUserId(), now);
        }
        SysAnnouncement entity = SysAnnouncement.builder().badge(request.getBadge().trim()).content(request.getContent().trim())
                .linkText(defaultText(request.getLinkText(), "查看详情"))
                .linkUrl(normalizeAnnouncementUrl(request.getLinkUrl()))
                .isActive(active).updatedBy(admin.getUserId()).updatedAt(now).build();
        announcementRepository.insert(entity);
        writeAuditLog(admin.getUserId(), GovernanceConstants.ACTION_ANNOUNCEMENT_SAVE, "ANNOUNCEMENT:" + entity.getId(),
                "before=null, after=" + announcementState(entity), clientIp);
        return toAnnouncementVO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AnnouncementVO updateAnnouncement(AuthenticatedUser admin, Long id,
                                             SaveAnnouncementRequest request, String clientIp) {
        SysAnnouncement existing = announcementRepository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, GovernanceConstants.MSG_ANNOUNCEMENT_NOT_FOUND));
        String before = announcementState(existing);
        existing.setBadge(request.getBadge().trim());
        existing.setContent(request.getContent().trim());
        existing.setLinkText(defaultText(request.getLinkText(), "查看详情"));
        existing.setLinkUrl(normalizeAnnouncementUrl(request.getLinkUrl()));
        if (request.getIsActive() != null) existing.setIsActive(request.getIsActive());
        existing.setUpdatedBy(admin.getUserId());
        existing.setUpdatedAt(LocalDateTime.now());
        if (Boolean.TRUE.equals(existing.getIsActive())) {
            announcementRepository.lockActive();
            announcementRepository.deactivateOthers(id, admin.getUserId(), existing.getUpdatedAt());
        }
        announcementRepository.update(existing);
        writeAuditLog(admin.getUserId(), GovernanceConstants.ACTION_ANNOUNCEMENT_SAVE, "ANNOUNCEMENT:" + id,
                "before=" + before + ", after=" + announcementState(existing), clientIp);
        return toAnnouncementVO(existing);
    }

    @Override
    public PageResult<AuditLogVO> listAuditLogs(AuditLogQueryRequest query) {
        if (query.getFrom() != null && query.getTo() != null && query.getFrom().isAfter(query.getTo())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "审计开始时间不能晚于结束时间");
        }
        PageResult<SysAuditLog> page = auditLogRepository.pageLogs(query.getActionType(), query.getOperatorId(),
                query.getFrom(), query.getTo(), query);
        List<SysAuditLog> records = page.getItems();
        if (records.isEmpty()) return PageResult.empty(query);
        Set<Long> operatorIds = records.stream().map(SysAuditLog::getOperatorId).collect(Collectors.toSet());
        Map<Long, SysUser> operators = userRepository.findByIds(operatorIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        List<AuditLogVO> items = records.stream().map(log -> AuditLogVO.builder().id(log.getId())
                .operatorId(log.getOperatorId()).operatorName(operators.get(log.getOperatorId()) == null
                        ? "" : operators.get(log.getOperatorId()).getDisplayName())
                .actionType(log.getActionType()).target(log.getTarget()).detail(log.getDetail())
                .clientIp(log.getClientIp()).createdAt(log.getCreatedAt()).build()).toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    private void takeDownTargetContent(ReportTargetType targetType, String targetId, Long adminId) {
        switch (targetType) {
            case DOCUMENT -> documentRepository.findIncludingTrashedForUpdate(targetId).ifPresent(doc -> {
                documentRepository.updateStatus(targetId, DocStatus.TAKEN_DOWN.getCode());
                notificationService.sendNotification(doc.getAuthorId(), adminId, NotificationCategory.SYSTEM,
                        NotificationConstants.EVENT_SYSTEM_NOTICE, "你的文档《" + doc.getTitle() + "》已被下架处理",
                        "因收到举报并核实违规，管理员已下架该文档。", "/docs/" + targetId, null);
            });
            case TOPIC -> topicService.removeReportedTopic(targetId).ifPresent(topic -> {
                notificationService.sendNotification(topic.getAuthorId(), adminId, NotificationCategory.SYSTEM,
                        NotificationConstants.EVENT_SYSTEM_NOTICE, "你的话题《" + topic.getTitle() + "》已被删除",
                        "因收到举报并核实违规，管理员已移除该话题。", "/circles/" + topic.getCircleId(), null);
            });
            case COMMENT -> commentRepository.findById(targetId).ifPresent(comment -> {
                if (Boolean.TRUE.equals(comment.getIsDeleted())) return;
                if (Integer.valueOf(CommentTargetType.DOCUMENT.getCode()).equals(comment.getTargetType())) {
                    documentRepository.findIncludingTrashedForUpdate(comment.getTargetId());
                } else if (Integer.valueOf(CommentTargetType.TOPIC.getCode()).equals(comment.getTargetType())) {
                    topicRepository.findByIdForUpdate(comment.getTargetId());
                }
                if (commentRepository.softDelete(targetId) > 0) {
                    if (Integer.valueOf(CommentTargetType.DOCUMENT.getCode()).equals(comment.getTargetType())) {
                        documentRepository.adjustCommentCount(comment.getTargetId(), -1);
                    } else if (Integer.valueOf(CommentTargetType.TOPIC.getCode()).equals(comment.getTargetType())) {
                        topicRepository.adjustReplyCount(comment.getTargetId(), -1);
                    }
                    notificationService.sendNotification(comment.getAuthorId(), adminId, NotificationCategory.SYSTEM,
                            NotificationConstants.EVENT_SYSTEM_NOTICE, "你发表的一条评论已被移除",
                            "因收到举报并核实违规，管理员已删除该评论。", "/notifications", null);
                }
            });
        }
    }

    private java.util.Optional<SysUser> findTargetAuthor(ReportTargetType type, String targetId) {
        Long authorId = switch (type) {
            case DOCUMENT -> documentRepository.findById(targetId).map(StudyDocument::getAuthorId).orElse(null);
            case TOPIC -> topicRepository.findById(targetId).map(CircleTopic::getAuthorId).orElse(null);
            case COMMENT -> commentRepository.findById(targetId).map(ContentComment::getAuthorId).orElse(null);
        };
        return authorId == null ? java.util.Optional.empty() : userRepository.findById(authorId);
    }

    private TargetSnapshot resolveTargetSnapshot(ReportTargetType type, String targetId) {
        return switch (type) {
            case DOCUMENT -> documentRepository.findById(targetId).map(d -> new TargetSnapshot(d.getTitle(), d.getSummary()))
                    .orElse(new TargetSnapshot("文档 " + targetId, ""));
            case TOPIC -> topicRepository.findById(targetId).map(t -> new TargetSnapshot(t.getTitle(), truncate(t.getContentMd(), 200)))
                    .orElse(new TargetSnapshot("话题 " + targetId, ""));
            case COMMENT -> commentRepository.findById(targetId).map(c -> new TargetSnapshot(truncate(c.getContent(), 60), truncate(c.getContent(), 200)))
                    .orElse(new TargetSnapshot("评论 " + targetId, ""));
        };
    }

    private void writeAuditLog(Long operatorId, String actionType, String target, String detail, String clientIp) {
        auditLogRepository.insert(SysAuditLog.builder().id("aud-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14))
                .operatorId(operatorId).actionType(actionType).target(truncate(target, 255)).detail(truncate(detail, 500))
                .clientIp(clientIp == null ? "" : clientIp).createdAt(LocalDateTime.now()).build());
    }

    private ReportVO toReportVO(ContentReport r, SysUser reporter) {
        ReportTargetType type = ReportTargetType.fromCode(r.getTargetType());
        String authorName = findTargetAuthor(type, r.getTargetId()).map(SysUser::getDisplayName).orElse("");
        return ReportVO.builder().id(r.getId()).reporterId(r.getReporterId())
                .reporterName(reporter == null ? "" : reporter.getDisplayName()).targetType(type.name())
                .targetId(r.getTargetId()).targetTitle(r.getTargetTitle()).targetAuthorName(authorName)
                .reason(r.getReason()).detail(r.getDetail()).snapshot(r.getSnapshot())
                .status(ReportStatus.fromCode(r.getStatus()).name()).resolverId(r.getResolverId())
                .resolutionNote(r.getResolutionNote()).createdAt(r.getCreatedAt()).resolvedAt(r.getResolvedAt()).build();
    }

    private AnnouncementVO toAnnouncementVO(SysAnnouncement a) {
        return AnnouncementVO.builder().id(a.getId()).badge(a.getBadge()).content(a.getContent())
                .linkText(a.getLinkText()).linkUrl(a.getLinkUrl()).isActive(Boolean.TRUE.equals(a.getIsActive()))
                .updatedBy(a.getUpdatedBy()).updatedAt(a.getUpdatedAt()).build();
    }

    private String announcementState(SysAnnouncement a) {
        return "id=" + a.getId() + ", badge=" + a.getBadge() + ", content=" + a.getContent()
                + ", linkText=" + a.getLinkText() + ", linkUrl=" + a.getLinkUrl() + ", active=" + a.getIsActive();
    }

    private String normalizeAnnouncementUrl(String value) {
        return UrlPolicy.requireWebUrl(defaultText(value, "/"), true,
                "公告链接必须是有效的 HTTP/HTTPS URL 或站内路径");
    }

    private String defaultText(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private String targetRoute(ReportTargetType type, String targetId) {
        return switch (type) {
            case DOCUMENT -> "/docs/" + targetId;
            case TOPIC -> "/notifications";
            case COMMENT -> "/notifications";
        };
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return "";
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }

    private record TargetSnapshot(String title, String preview) { }
}
