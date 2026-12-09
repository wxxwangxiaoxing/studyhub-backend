package com.studyhub.app.service.impl;

import com.studyhub.common.auth.RolePolicy;

import com.studyhub.app.dto.growth.ApplyCreatorRequest;
import com.studyhub.app.dto.growth.CreatorApplicationVO;
import com.studyhub.app.dto.growth.CreatorStatusVO;
import com.studyhub.app.dto.growth.ReviewCreatorApplicationRequest;
import com.studyhub.app.service.CreatorApplicationService;
import com.studyhub.app.service.NotificationService;
import com.studyhub.app.service.AuditLogRecorder;
import com.studyhub.app.util.UrlPolicy;
import com.studyhub.common.constant.AdminConstants;
import com.studyhub.common.constant.NotificationConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.CreatorApplicationStatus;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.model.CreatorApplication;
import com.studyhub.domain.model.SysRole;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.RoleRepository;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.domain.port.CreatorApplicationRepository;
import com.studyhub.common.auth.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CreatorApplicationServiceImpl implements CreatorApplicationService {

    private static final int REQUIRED_DOCS = 3;
    private static final int REQUIRED_LIKES = 10;

    private final CreatorApplicationRepository creatorApplicationMapper;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final AuditLogRecorder auditLogRecorder;

    @Override
    public CreatorStatusVO getMyCreatorStatus(AuthenticatedUser principal) {
        Long userId = principal.getUserId();
        List<String> roles = roleRepository.findRolesByUserId(userId).stream()
                .map(SysRole::getRoleCode)
                .toList();
        String currentRole = resolvePrimaryRole(roles);
        boolean isAuthorOrAdmin = roles.contains(RolePolicy.AUTHOR) || roles.contains(RolePolicy.ADMIN);

        int publishedDocCount = creatorApplicationMapper.countPublishedDocsByUser(userId);
        int totalLikes = creatorApplicationMapper.sumPublishedDocLikesByUser(userId);
        boolean eligible = !isAuthorOrAdmin && (publishedDocCount >= REQUIRED_DOCS || totalLikes >= REQUIRED_LIKES);

        CreatorApplication latest = creatorApplicationMapper.selectLatestByUserId(userId);
        SysUser user = userRepository.findById(userId).orElse(null);

        return CreatorStatusVO.builder()
                .currentRole(currentRole)
                .authorOrAdmin(isAuthorOrAdmin)
                .publishedDocCount(publishedDocCount)
                .totalLikes(totalLikes)
                .requiredDocs(REQUIRED_DOCS)
                .requiredLikes(REQUIRED_LIKES)
                .eligibleForAutoUpgrade(eligible)
                .latestApplication(latest != null ? toVO(latest, user) : null)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreatorApplicationVO applyForCreator(AuthenticatedUser principal, ApplyCreatorRequest request) {
        Long userId = principal.getUserId();
        userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "当前用户不存在"));
        List<String> roles = roleRepository.findRolesByUserId(userId).stream()
                .map(SysRole::getRoleCode)
                .toList();
        if (roles.contains(RolePolicy.AUTHOR) || roles.contains(RolePolicy.ADMIN)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "当前已是认证创作者或平台管理员，无需重复申请");
        }
        if (creatorApplicationMapper.selectPendingByUserId(userId) != null) {
            throw new BizException(ErrorCode.CONFLICT, "已有待审核的认证创作者申请，请耐心等待管理员处理");
        }

        String sampleDocUrl = UrlPolicy.requireWebUrl(request.getSampleDocUrl(), false,
                "代表笔记链接必须是有效的 HTTP/HTTPS URL");
        CreatorApplication entity = CreatorApplication.builder()
                .userId(userId)
                .specialty(request.getSpecialty().trim())
                .sampleDocUrl(sampleDocUrl)
                .reason(request.getReason() != null ? request.getReason().trim() : "")
                .status(CreatorApplicationStatus.PENDING)
                .build();
        creatorApplicationMapper.insert(entity);
        SysUser user = userRepository.findById(userId).orElse(null);
        return toVO(entity, user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreatorStatusVO autoUpgradeIfEligible(AuthenticatedUser principal) {
        Long userId = principal.getUserId();
        userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "当前用户不存在"));
        List<String> roles = roleRepository.findRolesByUserId(userId).stream()
                .map(SysRole::getRoleCode)
                .toList();
        if (roles.contains(RolePolicy.AUTHOR) || roles.contains(RolePolicy.ADMIN)) {
            return getMyCreatorStatus(principal);
        }

        int publishedDocCount = creatorApplicationMapper.countPublishedDocsByUser(userId);
        int totalLikes = creatorApplicationMapper.sumPublishedDocLikesByUser(userId);
        if (publishedDocCount < REQUIRED_DOCS && totalLikes < REQUIRED_LIKES) {
            throw new BizException(
                    ErrorCode.BAD_REQUEST,
                    "暂未达到自动认证条件（需累计发布 ≥ " + REQUIRED_DOCS + " 篇公开学习笔记或获得 ≥ " + REQUIRED_LIKES + " 个赞）"
            );
        }

        grantAuthorRole(userId, userId);
        auditLogRecorder.record(userId, AdminConstants.ACTION_USER_ROLE, "USER:" + userId,
                List.of(RolePolicy.MEMBER), List.of(RolePolicy.AUTHOR), "成长指标达标，系统自动认证通过", null);

        CreatorApplication pending = creatorApplicationMapper.selectPendingByUserId(userId);
        if (pending != null) {
            pending.setStatus(CreatorApplicationStatus.APPROVED);
            pending.setReviewerId(userId);
            pending.setReviewNote("成长指标达标，系统自动认证通过");
            pending.setReviewedAt(LocalDateTime.now());
            if (creatorApplicationMapper.updateReview(pending) == 0) {
                throw new BizException(ErrorCode.CONFLICT, "创作者申请已处理");
            }
        }

        notificationService.sendNotification(
                userId,
                userId,
                NotificationCategory.HONOR,
                NotificationConstants.EVENT_CREATOR_AUTO_UPGRADED,
                "恭喜！你已自动升级为「认证创作者」",
                "你的公开学习笔记或获赞数已达标，现已解锁大型压缩包附件上传与 AI 智能整理文档权限。",
                "/profile?tab=rbac",
                "CREATOR_UPGRADE:" + userId
        );

        return getMyCreatorStatus(principal);
    }

    @Override
    public List<CreatorApplicationVO> listApplications(String status) {
        CreatorApplicationStatus statusCode = parseStatusFilter(status);
        List<CreatorApplication> apps = creatorApplicationMapper.selectAll(statusCode);
        if (apps.isEmpty()) {
            return List.of();
        }
        Set<Long> userIds = apps.stream().map(CreatorApplication::getUserId).collect(Collectors.toSet());
        Map<Long, SysUser> userMap = userRepository.findByIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        return apps.stream().map(a -> toVO(a, userMap.get(a.getUserId()))).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreatorApplicationVO reviewApplication(AuthenticatedUser admin, Long applicationId,
                                                  ReviewCreatorApplicationRequest request, String clientIp) {
        Long adminId = admin.getUserId();
        CreatorApplication snapshot = creatorApplicationMapper.selectById(applicationId);
        if (snapshot == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "创作者申请记录不存在");
        }
        userRepository.findByIdForUpdate(snapshot.getUserId())
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "申请人不存在"));
        CreatorApplication app = creatorApplicationMapper.selectByIdForUpdate(applicationId);
        if (app == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "创作者申请记录不存在");
        }
        if (app.getStatus() != CreatorApplicationStatus.PENDING) {
            throw new BizException(ErrorCode.CONFLICT, "该申请已处理，请勿重复审核");
        }

        boolean approved = Boolean.TRUE.equals(request.getApproved());
        String note = request.getReviewNote() != null ? request.getReviewNote().trim() : "";
        CreatorApplicationStatus previous = app.getStatus();
        app.setStatus(approved ? CreatorApplicationStatus.APPROVED : CreatorApplicationStatus.REJECTED);
        app.setReviewerId(adminId);
        app.setReviewNote(note);
        app.setReviewedAt(LocalDateTime.now());
        if (creatorApplicationMapper.updateReview(app) == 0) {
            throw new BizException(ErrorCode.CONFLICT, "该申请已处理，请勿重复审核");
        }
        auditLogRecorder.record(adminId, AdminConstants.ACTION_CREATOR_REVIEW, "CREATOR_APPLICATION:" + applicationId,
                Map.of("status", previous.name()), Map.of("status", app.getStatus().name(), "approved", approved),
                note, clientIp);

        if (approved) {
            grantAuthorRole(app.getUserId(), adminId);
            notificationService.sendNotification(
                    app.getUserId(),
                    adminId,
                    NotificationCategory.HONOR,
                    NotificationConstants.EVENT_CREATOR_APPLICATION_APPROVED,
                    "恭喜！你的「认证创作者」申请已通过",
                    note.isEmpty() ? "管理员已为你授予认证创作者身份，现可上传大型压缩包附件与使用 AI 智能整理文档。" : note,
                    "/profile?tab=rbac",
                    "CREATOR_APPROVE:" + app.getId()
            );
        } else {
            notificationService.sendNotification(
                    app.getUserId(),
                    adminId,
                    NotificationCategory.SYSTEM,
                    NotificationConstants.EVENT_CREATOR_APPLICATION_REJECTED,
                    "你的「认证创作者」申请未通过",
                    note.isEmpty() ? "请补充代表学习笔记链接或技术方向说明后重新提交申请。" : note,
                    "/profile?tab=rbac",
                    "CREATOR_REJECT:" + app.getId()
            );
        }

        SysUser applicant = userRepository.findById(app.getUserId()).orElse(null);
        return toVO(app, applicant);
    }

    private void grantAuthorRole(Long targetUserId, Long operatorId) {
        List<String> existingRoles = roleRepository.findRolesByUserId(targetUserId).stream()
                .map(SysRole::getRoleCode)
                .toList();
        if (existingRoles.contains(RolePolicy.ADMIN) || existingRoles.contains(RolePolicy.AUTHOR)) {
            return;
        }
        SysRole authorRole = roleRepository.findByRoleCode(RolePolicy.AUTHOR)
                .orElseThrow(() -> new BizException(ErrorCode.INTERNAL_ERROR, "系统缺少 AUTHOR 角色定义"));
        roleRepository.addRoleIfAbsent(targetUserId, authorRole.getId(), operatorId);
    }

    private String resolvePrimaryRole(List<String> roles) {
        if (roles.contains(RolePolicy.ADMIN)) return RolePolicy.ADMIN;
        if (roles.contains(RolePolicy.AUTHOR)) return RolePolicy.AUTHOR;
        if (roles.contains(RolePolicy.MEMBER)) return RolePolicy.MEMBER;
        return RolePolicy.GUEST;
    }

    private CreatorApplicationStatus parseStatusFilter(String status) {
        return CreatorApplicationStatus.fromNameOrNull(status);
    }

    private String statusToString(CreatorApplicationStatus status) {
        return status == null ? CreatorApplicationStatus.PENDING.name() : status.name();
    }

    private CreatorApplicationVO toVO(CreatorApplication app, SysUser user) {
        return CreatorApplicationVO.builder()
                .id(app.getId())
                .userId(app.getUserId())
                .username(user != null ? user.getUsername() : "")
                .displayName(user != null ? user.getDisplayName() : "用户 #" + app.getUserId())
                .avatar(user != null ? user.getAvatar() : "")
                .specialty(app.getSpecialty())
                .sampleDocUrl(app.getSampleDocUrl())
                .reason(app.getReason())
                .status(statusToString(app.getStatus()))
                .reviewNote(app.getReviewNote())
                .reviewedAt(app.getReviewedAt())
                .createdAt(app.getCreatedAt())
                .build();
    }
}
