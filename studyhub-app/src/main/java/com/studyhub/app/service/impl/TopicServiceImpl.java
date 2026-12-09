package com.studyhub.app.service.impl;

import com.studyhub.common.auth.RolePolicy;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.circle.CreateTopicRequest;
import com.studyhub.app.dto.circle.ModerateTopicRequest;
import com.studyhub.app.dto.circle.TopicQueryRequest;
import com.studyhub.app.dto.circle.TopicVO;
import com.studyhub.app.service.SpeakingPolicy;
import com.studyhub.app.service.NotificationService;
import com.studyhub.app.service.TopicService;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.constant.CircleConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.CircleStatus;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.enums.TopicKind;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.domain.event.DomainEventPublisher;
import com.studyhub.domain.event.HonorActivityChangedEvent;
import com.studyhub.domain.model.CircleTopic;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.model.StudyCircle;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.CircleRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.TopicRepository;
import com.studyhub.domain.port.CommentRepository;
import com.studyhub.domain.enums.CommentTargetType;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.common.auth.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 圈子话题与治理服务实现。
 */
@Service
@RequiredArgsConstructor
public class TopicServiceImpl implements TopicService {

    private final TopicRepository topicRepository;
    private final CommentRepository commentRepository;
    private final CircleRepository circleRepository;
    private final DocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;
    private final DomainEventPublisher domainEventPublisher;

    @Override
    public PageResult<TopicVO> listTopics(TopicQueryRequest query) {
        boolean essenceOnly = "ESSENCE".equalsIgnoreCase(query.getKind());
        TopicKind kind = essenceOnly ? null : TopicKind.fromNameOrNull(query.getKind());
        Integer kindCode = kind == null ? null : kind.getCode();

        PageResult<CircleTopic> page = topicRepository.pageTopics(
                query.getCircleId(), kindCode, essenceOnly, query);
        List<CircleTopic> topics = page.getItems();
        if (topics.isEmpty()) {
            return PageResult.of(Collections.emptyList(), page.getTotal(), page.getPage(), page.getSize());
        }

        Set<Long> authorIds = topics.stream().map(CircleTopic::getAuthorId).collect(Collectors.toSet());
        Map<Long, SysUser> authorMap = userRepository.findByIds(authorIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));

        Set<String> circleIds = topics.stream().map(CircleTopic::getCircleId).collect(Collectors.toSet());
        Map<String, StudyCircle> circleMap = circleRepository.findByIds(circleIds).stream()
                .collect(Collectors.toMap(StudyCircle::getId, Function.identity(), (a, b) -> a));

        List<TopicVO> items = topics.stream()
                .map(t -> toVO(t, circleMap.get(t.getCircleId()), authorMap.get(t.getAuthorId())))
                .toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    @Override
    public TopicVO getTopicDetail(String topicId) {
        CircleTopic topic = requireTopic(topicId);
        StudyCircle circle = circleRepository.findById(topic.getCircleId()).orElse(null);
        SysUser author = userRepository.findById(topic.getAuthorId()).orElse(null);
        return toVO(topic, circle, author);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TopicVO createTopic(AuthenticatedUser principal, String circleId, CreateTopicRequest request) {
        StudyCircle circle = circleRepository.findById(circleId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CircleConstants.MSG_CIRCLE_NOT_FOUND));
        if (!Integer.valueOf(CircleStatus.ACTIVE.getCode()).equals(circle.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, CircleConstants.MSG_CIRCLE_ARCHIVED);
        }

        boolean isAdmin = principal.getRoles() != null && principal.getRoles().contains(RolePolicy.ADMIN);
        if (!isAdmin && !circleRepository.isMember(circleId, principal.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, CircleConstants.MSG_NOT_CIRCLE_MEMBER);
        }

        SysUser author = SpeakingPolicy.requireAllowed(userRepository, principal.getUserId());

        TopicKind kind = TopicKind.fromNameOrNull(request.getKind());
        if (kind == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, CircleConstants.MSG_INVALID_TOPIC_KIND);
        }
        String relatedDocId = request.getRelatedDocId() == null || request.getRelatedDocId().isBlank()
                ? null : request.getRelatedDocId().trim();
        if (relatedDocId != null) {
            StudyDocument relatedDoc = documentRepository.findByIdForUpdate(relatedDocId)
                    .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "关联文档不存在"));
            if (!Integer.valueOf(DocStatus.PUBLISHED.getCode()).equals(relatedDoc.getStatus())) {
                throw new BizException(ErrorCode.BAD_REQUEST, "只能关联已发布的文档");
            }
        }

        String topicId = "top-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        CircleTopic topic = CircleTopic.builder()
                .id(topicId)
                .circleId(circleId)
                .authorId(principal.getUserId())
                .kind(kind.getCode())
                .title(request.getTitle().trim())
                .contentMd(request.getContentMd())
                .tagsJson(serializeList(request.getTags()))
                .relatedDocId(relatedDocId)
                .imagesJson(serializeList(request.getImages()))
                .isPinned(false)
                .isEssence(false)
                .likeCount(0)
                .replyCount(0)
                .createdAt(LocalDateTime.now())
                .build();

        topicRepository.insert(topic);
        circleRepository.adjustTopicCount(circleId, 1);
        domainEventPublisher.publish(HonorActivityChangedEvent.forUser(author.getId()));
        return toVO(topic, circle, author);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TopicVO moderateTopic(AuthenticatedUser principal, String topicId, ModerateTopicRequest request) {
        CircleTopic topic = requireTopic(topicId);
        StudyCircle circle = circleRepository.findById(topic.getCircleId())
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CircleConstants.MSG_CIRCLE_NOT_FOUND));

        boolean isAdmin = principal.getRoles() != null && principal.getRoles().contains(RolePolicy.ADMIN);
        if (!circle.getOwnerId().equals(principal.getUserId()) && !isAdmin) {
            throw new BizException(ErrorCode.FORBIDDEN, CircleConstants.MSG_CIRCLE_FORBIDDEN);
        }

        boolean wasPinned = Boolean.TRUE.equals(topic.getIsPinned());
        boolean nextPinned = request.getIsPinned() != null ? request.getIsPinned() : wasPinned;
        boolean newlyPinned = !wasPinned && nextPinned;
        boolean nextEssence = request.getIsEssence() != null ? request.getIsEssence() : Boolean.TRUE.equals(topic.getIsEssence());
        topicRepository.updateModeration(topicId, nextPinned, nextEssence);
        topic.setIsPinned(nextPinned);
        topic.setIsEssence(nextEssence);

        if (nextPinned || nextEssence) {
            notificationService.sendNotification(
                    topic.getAuthorId(),
                    principal.getUserId(),
                    NotificationCategory.CIRCLE,
                    CircleConstants.EVENT_TOPIC_PINNED,
                    "你的话题《" + topic.getTitle() + "》已被设为置顶/精华",
                    "所属圈子：" + circle.getName(),
                    "/topics/" + topicId,
                    newlyPinned ? CircleConstants.DEDUP_TOPIC_PIN_PREFIX + topicId
                            : CircleConstants.DEDUP_TOPIC_MOD_PREFIX + topicId + ":" + nextPinned + ":" + nextEssence
            );
        }

        if (newlyPinned && !topic.getAuthorId().equals(principal.getUserId())) {
            domainEventPublisher.publish(HonorActivityChangedEvent.forTopicPin(topic.getAuthorId()));
        }
        SysUser author = userRepository.findById(topic.getAuthorId()).orElse(null);
        return toVO(topic, circle, author);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTopic(AuthenticatedUser principal, String topicId) {
        CircleTopic topic = topicRepository.findByIdForUpdate(topicId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CircleConstants.MSG_TOPIC_NOT_FOUND));
        StudyCircle circle = circleRepository.findById(topic.getCircleId()).orElse(null);
        boolean isAdmin = principal.getRoles() != null && principal.getRoles().contains(RolePolicy.ADMIN);
        boolean isOwner = circle != null && circle.getOwnerId().equals(principal.getUserId());

        if (!topic.getAuthorId().equals(principal.getUserId()) && !isOwner && !isAdmin) {
            throw new BizException(ErrorCode.FORBIDDEN, CircleConstants.MSG_TOPIC_FORBIDDEN);
        }

        removeLockedTopic(topic);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Optional<CircleTopic> removeReportedTopic(String topicId) {
        var topic = topicRepository.findByIdForUpdate(topicId);
        topic.ifPresent(this::removeLockedTopic);
        return topic;
    }

    private void removeLockedTopic(CircleTopic topic) {
        commentRepository.softDeleteByTarget(CommentTargetType.TOPIC.getCode(), topic.getId());
        topicRepository.deleteById(topic.getId());
        circleRepository.adjustTopicCount(topic.getCircleId(), -1);
    }

    private CircleTopic requireTopic(String topicId) {
        return topicRepository.findById(topicId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CircleConstants.MSG_TOPIC_NOT_FOUND));
    }

    private TopicVO toVO(CircleTopic t, StudyCircle circle, SysUser author) {
        return TopicVO.builder()
                .id(t.getId())
                .circleId(t.getCircleId())
                .circleName(circle == null ? "" : circle.getName())
                .authorId(t.getAuthorId())
                .authorName(author == null ? "" : author.getDisplayName())
                .authorAvatar(author == null ? "" : author.getAvatar())
                .kind(TopicKind.fromCode(t.getKind()).name())
                .title(t.getTitle())
                .contentMd(t.getContentMd())
                .tags(parseList(t.getTagsJson()))
                .relatedDocId(t.getRelatedDocId())
                .images(parseList(t.getImagesJson()))
                .isPinned(Boolean.TRUE.equals(t.getIsPinned()))
                .isEssence(Boolean.TRUE.equals(t.getIsEssence()))
                .likeCount(t.getLikeCount())
                .replyCount(t.getReplyCount())
                .createdAt(t.getCreatedAt())
                .build();
    }

    private String serializeList(List<String> list) {
        List<String> clean = list == null ? Collections.emptyList()
                : list.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
        try {
            return objectMapper.writeValueAsString(clean);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private List<String> parseList(String json) {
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
