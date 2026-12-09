package com.studyhub.app.service.impl;

import com.studyhub.common.auth.RolePolicy;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.circle.CircleJoinRequestVO;
import com.studyhub.app.dto.circle.CircleQueryRequest;
import com.studyhub.app.dto.circle.CircleVO;
import com.studyhub.app.dto.circle.CreateCircleRequest;
import com.studyhub.app.dto.circle.JoinRequestBody;
import com.studyhub.app.dto.circle.ReviewJoinRequest;
import com.studyhub.app.dto.circle.UpdateCirclePolicyRequest;
import com.studyhub.app.service.CircleService;
import com.studyhub.app.service.DictService;
import com.studyhub.app.service.NotificationService;
import com.studyhub.app.util.UrlPolicy;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.constant.CircleConstants;
import com.studyhub.common.constant.DictConstants;
import com.studyhub.common.constant.DocConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.CircleJoinPolicy;
import com.studyhub.domain.enums.CircleJoinStatus;
import com.studyhub.domain.enums.CircleMemberRole;
import com.studyhub.domain.enums.CircleStatus;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.model.CircleJoinRequest;
import com.studyhub.domain.model.StudyCircle;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.CircleRepository;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.common.auth.AuthenticatedUser;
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

/**
 * 学习圈子与入圈审批服务实现。
 */
@Service
@RequiredArgsConstructor
public class CircleServiceImpl implements CircleService {

    private final CircleRepository circleRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;
    private final DictService dictService;

    /** 批量补充圈主、成员关系与待审批状态，避免逐个圈子查询。 */
    @Override
    public PageResult<CircleVO> listCircles(CircleQueryRequest query, AuthenticatedUser currentUser) {
        Long currentUserId = currentUser == null ? null : currentUser.getUserId();
        if (query.isJoinedOnly() && currentUserId == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录查看已加入的圈子");
        }
        Long joinedFilter = query.isJoinedOnly() ? currentUserId : null;
        PageResult<StudyCircle> page = circleRepository.pageCircles(
                query.getCategory(), query.getRecommended(), joinedFilter, query);
        List<StudyCircle> circles = page.getItems();
        if (circles.isEmpty()) {
            return PageResult.of(Collections.emptyList(), page.getTotal(), page.getPage(), page.getSize());
        }

        Set<Long> ownerIds = circles.stream().map(StudyCircle::getOwnerId).collect(Collectors.toSet());
        Map<Long, SysUser> ownerMap = usersById(ownerIds);

        List<String> circleIds = circles.stream().map(StudyCircle::getId).toList();
        // “我已加入”通过成员表筛选，分页结果里的圈子均已加入。
        Set<String> joinedIds = currentUserId == null || joinedFilter != null
                ? Collections.emptySet()
                : circleRepository.findJoinedCircleIds(currentUserId, circleIds);
        Set<String> pendingIds = currentUserId == null
                ? Collections.emptySet()
                : circleRepository.findPendingCircleIds(currentUserId, circleIds);

        List<CircleVO> items = circles.stream()
                .map(c -> toVO(c, ownerMap.get(c.getOwnerId()),
                        joinedFilter != null || joinedIds.contains(c.getId()), pendingIds.contains(c.getId())))
                .toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    /** 按当前用户身份组装圈子详情。 */
    @Override
    public CircleVO getCircleDetail(String circleId, AuthenticatedUser currentUser) {
        return toDetailVO(requireCircle(circleId), currentUser);
    }

    /** 校验分类、策略和头像地址，并同时保存圈子与圈主成员关系。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CircleVO createCircle(AuthenticatedUser principal, CreateCircleRequest request) {
        String category = request.getCategory().trim();
        if (!dictService.listActiveLabelsByType(DictConstants.DOC_CATEGORY).contains(category)) {
            throw new BizException(ErrorCode.BAD_REQUEST, DocConstants.MSG_INVALID_CATEGORY);
        }
        CircleJoinPolicy policy = requireJoinPolicy(request.getJoinPolicy());

        String avatarUrl = UrlPolicy.requireWebUrl(request.getAvatarUrl(), true,
                "圈子头像必须是有效的 HTTP/HTTPS URL 或站内路径");
        String id = "cir-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String slug = "circle-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        StudyCircle circle = StudyCircle.builder()
                .id(id)
                .name(request.getName().trim())
                .slug(slug)
                .category(category)
                .joinPolicy(policy.getCode())
                .status(CircleStatus.ACTIVE.getCode())
                .description(request.getDescription() == null ? "" : request.getDescription().trim())
                .avatarUrl(avatarUrl)
                .ownerId(principal.getUserId())
                .memberCount(1)
                .topicCount(0)
                .recommended(false)
                .rulesJson(serializeRules(request.getRules()))
                .createdAt(LocalDateTime.now())
                .build();

        circleRepository.insertCircleWithOwner(circle);
        SysUser owner = userRepository.findById(principal.getUserId()).orElse(null);
        return toVO(circle, owner, true, false);
    }

    /** 锁定圈子后检查状态和准入策略，再登记成员。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void joinCircle(Long userId, String circleId) {
        StudyCircle circle = requireCircleForUpdate(circleId);
        requireActive(circle);
        if (Integer.valueOf(CircleJoinPolicy.APPROVAL.getCode()).equals(circle.getJoinPolicy())) {
            throw new BizException(ErrorCode.CONFLICT, CircleConstants.MSG_CIRCLE_REQUIRES_APPROVAL);
        }
        if (circleRepository.isMember(circleId, userId)) {
            return;
        }
        circleRepository.joinCircle(circleId, userId, CircleMemberRole.MEMBER.getCode());
    }

    /** 在锁定圈子的事务内检查圈主身份并移除成员关系。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void leaveCircle(Long userId, String circleId) {
        StudyCircle circle = requireCircleForUpdate(circleId);
        if (circle.getOwnerId().equals(userId)) {
            throw new BizException(ErrorCode.CONFLICT, CircleConstants.MSG_OWNER_CANNOT_LEAVE);
        }
        circleRepository.leaveCircle(circleId, userId);
    }

    /** 锁定圈子以串行检查申请资格和重复申请，写入后通知圈主。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CircleJoinRequestVO submitJoinRequest(Long userId, String circleId, JoinRequestBody body) {
        StudyCircle circle = requireCircleForUpdate(circleId);
        requireActive(circle);
        if (Integer.valueOf(CircleJoinPolicy.PUBLIC.getCode()).equals(circle.getJoinPolicy())) {
            throw new BizException(ErrorCode.CONFLICT, CircleConstants.MSG_CIRCLE_PUBLIC_NO_REQUEST);
        }
        if (circleRepository.isMember(circleId, userId)) {
            throw new BizException(ErrorCode.CONFLICT, CircleConstants.MSG_ALREADY_JOINED);
        }
        if (circleRepository.findPendingRequest(circleId, userId).isPresent()) {
            throw new BizException(ErrorCode.CONFLICT, CircleConstants.MSG_PENDING_REQUEST_EXISTS);
        }

        String reqId = "cjr-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String reason = body == null || body.getReason() == null ? "" : body.getReason().trim();
        CircleJoinRequest entity = CircleJoinRequest.builder()
                .id(reqId)
                .circleId(circleId)
                .applicantId(userId)
                .reason(reason)
                .status(CircleJoinStatus.PENDING.getCode())
                .createdAt(LocalDateTime.now())
                .build();
        try {
            circleRepository.insertJoinRequest(entity);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.CONFLICT, CircleConstants.MSG_PENDING_REQUEST_EXISTS);
        }

        notificationService.sendNotification(
                circle.getOwnerId(),
                userId,
                NotificationCategory.CIRCLE,
                CircleConstants.EVENT_CIRCLE_JOIN_REQUEST,
                "「" + circle.getName() + "」收到新的入圈申请",
                reason,
                "/circles/" + circleId,
                null
        );

        SysUser applicant = userRepository.findById(userId).orElse(null);
        return toJoinRequestVO(entity, applicant);
    }

    /** 删除申请人本人尚待审批的申请。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelJoinRequest(Long userId, String circleId) {
        requireCircle(circleId);
        circleRepository.deletePendingJoinRequest(circleId, userId);
    }

    /** 校验管理权限后查询申请，并批量补充申请人信息。 */
    @Override
    public List<CircleJoinRequestVO> listJoinRequests(AuthenticatedUser principal, String circleId, String status) {
        StudyCircle circle = requireCircle(circleId);
        requireOwnerOrAdmin(circle, principal);

        CircleJoinStatus filterStatus = CircleJoinStatus.fromNameOrNull(status);
        Integer statusCode = filterStatus == null ? null : filterStatus.getCode();
        List<CircleJoinRequest> list = circleRepository.listJoinRequests(circleId, statusCode);
        if (list.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> applicantIds = list.stream().map(CircleJoinRequest::getApplicantId).collect(Collectors.toSet());
        Map<Long, SysUser> userMap = usersById(applicantIds);

        return list.stream().map(r -> toJoinRequestVO(r, userMap.get(r.getApplicantId()))).toList();
    }

    /** 依次锁定圈子和申请，在同一事务内保存审批结果及成员变更。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CircleJoinRequestVO reviewJoinRequest(AuthenticatedUser principal, String circleId, String reqId, ReviewJoinRequest request) {
        StudyCircle circle = requireCircleForUpdate(circleId);
        requireOwnerOrAdmin(circle, principal);

        CircleJoinRequest req = circleRepository.findJoinRequestByIdForUpdate(reqId)
                .filter(r -> circleId.equals(r.getCircleId()))
                .filter(r -> Integer.valueOf(CircleJoinStatus.PENDING.getCode()).equals(r.getStatus()))
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CircleConstants.MSG_JOIN_REQUEST_NOT_FOUND));

        boolean approved = Boolean.TRUE.equals(request.getApproved());
        CircleJoinStatus nextStatus = approved ? CircleJoinStatus.APPROVED : CircleJoinStatus.REJECTED;
        String reviewNote = request.getReviewNote() == null ? "" : request.getReviewNote().trim();
        int updated = circleRepository.reviewJoinRequest(reqId, nextStatus.getCode(), principal.getUserId(),
                LocalDateTime.now(), reviewNote, approved);
        if (updated == 0) {
            throw new BizException(ErrorCode.CONFLICT, "入圈申请已处理，请勿重复审核");
        }

        notificationService.sendNotification(
                req.getApplicantId(),
                principal.getUserId(),
                NotificationCategory.CIRCLE,
                approved ? CircleConstants.EVENT_CIRCLE_JOIN_APPROVED : CircleConstants.EVENT_CIRCLE_JOIN_REJECTED,
                approved ? "你的入圈申请已通过：「" + circle.getName() + "」" : "你的入圈申请未通过：「" + circle.getName() + "」",
                reviewNote.isEmpty()
                        ? (approved ? "现在可以在圈子内发布话题与参与讨论" : "如需再次申请可补充说明后重新提交")
                        : reviewNote,
                "/circles/" + circleId,
                null
        );
        SysUser applicant = userRepository.findById(req.getApplicantId()).orElse(null);
        req.setStatus(nextStatus.getCode());
        return toJoinRequestVO(req, applicant);
    }

    /** 锁定圈子后校验管理权限，保存策略并组装最新详情。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CircleVO updatePolicy(AuthenticatedUser principal, String circleId, UpdateCirclePolicyRequest request) {
        StudyCircle circle = requireCircleForUpdate(circleId);
        requireOwnerOrAdmin(circle, principal);
        CircleJoinPolicy policy = requireJoinPolicy(request.getJoinPolicy());
        circleRepository.updateJoinPolicy(circleId, policy.getCode());
        circle.setJoinPolicy(policy.getCode());
        return toDetailVO(circle, principal);
    }

    /** 读取指定圈子，缺失时抛出业务异常。 */
    private StudyCircle requireCircle(String circleId) {
        return circleRepository.findById(circleId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CircleConstants.MSG_CIRCLE_NOT_FOUND));
    }

    /** 在写事务内读取并锁定指定圈子。 */
    private StudyCircle requireCircleForUpdate(String circleId) {
        return circleRepository.findByIdForUpdate(circleId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CircleConstants.MSG_CIRCLE_NOT_FOUND));
    }

    /** 检查圈子是否允许新成员加入或发起申请。 */
    private void requireActive(StudyCircle circle) {
        if (!Integer.valueOf(CircleStatus.ACTIVE.getCode()).equals(circle.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, CircleConstants.MSG_CIRCLE_ARCHIVED);
        }
    }

    /** 解析准入策略名称，无效时抛出参数错误。 */
    private CircleJoinPolicy requireJoinPolicy(String name) {
        CircleJoinPolicy policy = CircleJoinPolicy.fromNameOrNull(name);
        if (policy == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, CircleConstants.MSG_INVALID_POLICY);
        }
        return policy;
    }

    /** 校验当前用户是该圈圈主或平台管理员。 */
    private void requireOwnerOrAdmin(StudyCircle circle, AuthenticatedUser principal) {
        boolean isAdmin = principal.getRoles() != null && principal.getRoles().contains(RolePolicy.ADMIN);
        if (!circle.getOwnerId().equals(principal.getUserId()) && !isAdmin) {
            throw new BizException(ErrorCode.FORBIDDEN, CircleConstants.MSG_CIRCLE_FORBIDDEN);
        }
    }

    /** 批量查询用户并按用户 ID 建立索引。 */
    private Map<Long, SysUser> usersById(Set<Long> ids) {
        return userRepository.findByIds(ids).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (first, duplicate) -> first));
    }

    /** 查询圈主与当前用户状态，并组装圈子详情。 */
    private CircleVO toDetailVO(StudyCircle circle, AuthenticatedUser currentUser) {
        SysUser owner = userRepository.findById(circle.getOwnerId()).orElse(null);
        Long userId = currentUser == null ? null : currentUser.getUserId();
        boolean joined = userId != null && circleRepository.isMember(circle.getId(), userId);
        boolean pending = userId != null && circleRepository.findPendingRequest(circle.getId(), userId).isPresent();
        return toVO(circle, owner, joined, pending);
    }

    /** 将圈子实体与用户相关状态转换为响应对象。 */
    private CircleVO toVO(StudyCircle c, SysUser owner, boolean joined, boolean pending) {
        return CircleVO.builder()
                .id(c.getId())
                .name(c.getName())
                .slug(c.getSlug())
                .category(c.getCategory())
                .joinPolicy(CircleJoinPolicy.fromCode(c.getJoinPolicy()).name())
                .status(CircleStatus.fromCode(c.getStatus()).name())
                .description(c.getDescription())
                .avatarUrl(c.getAvatarUrl())
                .ownerId(c.getOwnerId())
                .ownerName(owner == null ? "" : owner.getDisplayName())
                .memberCount(c.getMemberCount())
                .topicCount(c.getTopicCount())
                .recommended(Boolean.TRUE.equals(c.getRecommended()))
                .rules(parseRules(c.getRulesJson()))
                .joined(joined)
                .hasPendingRequest(pending)
                .createdAt(c.getCreatedAt())
                .build();
    }

    /** 将申请实体与申请人资料转换为响应对象。 */
    private CircleJoinRequestVO toJoinRequestVO(CircleJoinRequest r, SysUser applicant) {
        return CircleJoinRequestVO.builder()
                .id(r.getId())
                .circleId(r.getCircleId())
                .applicantId(r.getApplicantId())
                .applicantName(applicant == null ? "" : applicant.getDisplayName())
                .applicantAvatar(applicant == null ? "" : applicant.getAvatar())
                .reason(r.getReason())
                .status(CircleJoinStatus.fromCode(r.getStatus()).name())
                .createdAt(r.getCreatedAt())
                .build();
    }

    /** 清理空白规则并序列化，失败时保存空数组。 */
    private String serializeRules(List<String> rules) {
        List<String> clean = rules == null ? Collections.emptyList()
                : rules.stream().filter(r -> r != null && !r.isBlank()).map(String::trim).toList();
        try {
            return objectMapper.writeValueAsString(clean);
        } catch (Exception ex) {
            return "[]";
        }
    }

    /** 读取规则列表，缺失或解析失败时返回空列表。 */
    private List<String> parseRules(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }
}
