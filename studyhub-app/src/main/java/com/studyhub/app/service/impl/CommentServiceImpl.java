package com.studyhub.app.service.impl;

import com.studyhub.common.auth.RolePolicy;

import com.studyhub.app.dto.comment.CommentVO;
import com.studyhub.app.dto.comment.CreateCommentRequest;
import com.studyhub.app.service.CommentService;
import com.studyhub.app.service.SpeakingPolicy;
import com.studyhub.app.service.NotificationService;
import com.studyhub.common.constant.CircleConstants;
import com.studyhub.common.constant.CommentConstants;
import com.studyhub.common.constant.DocConstants;
import com.studyhub.common.constant.NotificationConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.CommentTargetType;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.model.CircleTopic;
import com.studyhub.domain.event.DomainEventPublisher;
import com.studyhub.domain.event.HonorActivityChangedEvent;
import com.studyhub.domain.model.ContentComment;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.CommentRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.TopicRepository;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.common.auth.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 评论服务实现。
 */
@Service
@RequiredArgsConstructor
public class CommentServiceImpl implements CommentService {

    private final CommentRepository commentRepository;
    private final DocumentRepository documentRepository;
    private final TopicRepository topicRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final DomainEventPublisher domainEventPublisher;

    @Override
    public List<CommentVO> listDocumentComments(String docId, AuthenticatedUser currentUser) {
        StudyDocument doc = documentRepository.findById(docId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, DocConstants.MSG_DOC_NOT_FOUND));

        DocStatus status = DocStatus.fromCode(doc.getStatus());
        if (status != DocStatus.PUBLISHED && !canManageDocument(doc, currentUser)) {
            throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DOC_FORBIDDEN);
        }
        return buildNestedComments(commentRepository.listByTarget(CommentTargetType.DOCUMENT.getCode(), docId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommentVO createDocumentComment(AuthenticatedUser principal, String docId, CreateCommentRequest request) {
        StudyDocument doc = documentRepository.findByIdForUpdate(docId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, DocConstants.MSG_DOC_NOT_FOUND));
        if (!Integer.valueOf(DocStatus.PUBLISHED.getCode()).equals(doc.getStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, DocConstants.MSG_DOC_FORBIDDEN);
        }

        CommentVO created = createCommentInternal(
                principal,
                CommentTargetType.DOCUMENT,
                docId,
                doc.getAuthorId(),
                doc.getTitle(),
                "/docs/" + docId,
                NotificationConstants.EVENT_DOC_COMMENT,
                "你的文档《" + doc.getTitle() + "》收到了新评论",
                request
        );
        documentRepository.adjustCommentCount(docId, 1);
        domainEventPublisher.publish(HonorActivityChangedEvent.forUser(principal.getUserId()));
        return created;
    }

    @Override
    public List<CommentVO> listTopicComments(String topicId) {
        topicRepository.findById(topicId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CircleConstants.MSG_TOPIC_NOT_FOUND));
        return buildNestedComments(commentRepository.listByTarget(CommentTargetType.TOPIC.getCode(), topicId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommentVO createTopicComment(AuthenticatedUser principal, String topicId, CreateCommentRequest request) {
        CircleTopic topic = topicRepository.findByIdForUpdate(topicId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CircleConstants.MSG_TOPIC_NOT_FOUND));

        CommentVO created = createCommentInternal(
                principal,
                CommentTargetType.TOPIC,
                topicId,
                topic.getAuthorId(),
                topic.getTitle(),
                "/topics/" + topicId,
                CircleConstants.EVENT_TOPIC_REPLY,
                "你的话题《" + topic.getTitle() + "》收到了新回复",
                request
        );
        topicRepository.adjustReplyCount(topicId, 1);
        domainEventPublisher.publish(HonorActivityChangedEvent.forUser(principal.getUserId()));
        return created;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteComment(AuthenticatedUser principal, String commentId) {
        ContentComment comment = commentRepository.findById(commentId)
                .filter(c -> !Boolean.TRUE.equals(c.getIsDeleted()))
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, CommentConstants.MSG_COMMENT_NOT_FOUND));

        boolean isAdmin = principal.getRoles() != null && principal.getRoles().contains(RolePolicy.ADMIN);
        if (!comment.getAuthorId().equals(principal.getUserId()) && !isAdmin) {
            throw new BizException(ErrorCode.FORBIDDEN, CommentConstants.MSG_COMMENT_FORBIDDEN);
        }

        if (Integer.valueOf(CommentTargetType.DOCUMENT.getCode()).equals(comment.getTargetType())) {
            documentRepository.findIncludingTrashedForUpdate(comment.getTargetId());
        } else if (Integer.valueOf(CommentTargetType.TOPIC.getCode()).equals(comment.getTargetType())) {
            topicRepository.findByIdForUpdate(comment.getTargetId());
        }
        if (commentRepository.softDelete(commentId) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, CommentConstants.MSG_COMMENT_NOT_FOUND);
        }
        domainEventPublisher.publish(HonorActivityChangedEvent.forUser(comment.getAuthorId()));
        if (Integer.valueOf(CommentTargetType.DOCUMENT.getCode()).equals(comment.getTargetType())) {
            documentRepository.adjustCommentCount(comment.getTargetId(), -1);
        } else if (Integer.valueOf(CommentTargetType.TOPIC.getCode()).equals(comment.getTargetType())) {
            topicRepository.adjustReplyCount(comment.getTargetId(), -1);
        }
    }

    private CommentVO createCommentInternal(AuthenticatedUser principal,
                                            CommentTargetType targetType,
                                            String targetId,
                                            Long targetOwnerId,
                                            String targetTitle,
                                            String routePrefix,
                                            String primaryEventType,
                                            String primaryTitle,
                                            CreateCommentRequest request) {
        SpeakingPolicy.requireAllowed(userRepository, principal.getUserId());
        String parentId = request.getParentId() == null || request.getParentId().isBlank()
                ? null : request.getParentId().trim();
        ContentComment parentComment = null;
        if (parentId != null) {
            parentComment = commentRepository.findById(parentId)
                    .filter(c -> !Boolean.TRUE.equals(c.getIsDeleted()))
                    .filter(c -> Integer.valueOf(targetType.getCode()).equals(c.getTargetType()))
                    .filter(c -> targetId.equals(c.getTargetId()))
                    .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, CommentConstants.MSG_PARENT_COMMENT_INVALID));
        }
        if (request.getReplyToUserId() != null) {
            SysUser replyToUser = userRepository.findById(request.getReplyToUserId())
                    .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "被回复用户不存在"));
            if (parentComment != null && !parentComment.getAuthorId().equals(replyToUser.getId())) {
                throw new BizException(ErrorCode.BAD_REQUEST, "被回复用户必须与父评论作者一致");
            }
        }

        String commentId = "cmt-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String content = request.getContent().trim();
        ContentComment entity = ContentComment.builder()
                .id(commentId)
                .targetType(targetType.getCode())
                .targetId(targetId)
                .parentId(parentId)
                .replyToUserId(request.getReplyToUserId())
                .authorId(principal.getUserId())
                .content(content)
                .likeCount(0)
                .isDeleted(false)
                .createdAt(LocalDateTime.now())
                .build();
        commentRepository.insert(entity);

        String targetRoute = routePrefix + "?commentId=" + commentId;
        notificationService.sendNotification(
                targetOwnerId,
                principal.getUserId(),
                NotificationCategory.INTERACTION,
                primaryEventType,
                primaryTitle,
                content,
                targetRoute,
                null
        );

        Long replyRecipient = request.getReplyToUserId() != null
                ? request.getReplyToUserId()
                : (parentComment != null ? parentComment.getAuthorId() : null);
        if (replyRecipient != null && !replyRecipient.equals(targetOwnerId)) {
            notificationService.sendNotification(
                    replyRecipient,
                    principal.getUserId(),
                    NotificationCategory.INTERACTION,
                    NotificationConstants.EVENT_COMMENT_REPLY,
                    "你在《" + targetTitle + "》的评论收到了新回复",
                    content,
                    targetRoute,
                    null
            );
        }

        Set<Long> lookupIds = new LinkedHashSet<>();
        lookupIds.add(principal.getUserId());
        if (request.getReplyToUserId() != null) {
            lookupIds.add(request.getReplyToUserId());
        }
        Map<Long, SysUser> userMap = userRepository.findByIds(lookupIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        return toVO(entity, userMap, parentId == null);
    }

    private List<CommentVO> buildNestedComments(List<ContentComment> allComments) {
        if (allComments.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> userIds = new LinkedHashSet<>();
        for (ContentComment c : allComments) {
            userIds.add(c.getAuthorId());
            if (c.getReplyToUserId() != null) {
                userIds.add(c.getReplyToUserId());
            }
        }
        Map<Long, SysUser> userMap = userRepository.findByIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));

        Map<String, CommentVO> commentMap = new LinkedHashMap<>();
        for (ContentComment comment : allComments) {
            commentMap.put(comment.getId(), toVO(comment, userMap, true));
        }
        List<CommentVO> roots = new ArrayList<>();
        for (ContentComment comment : allComments) {
            CommentVO current = commentMap.get(comment.getId());
            CommentVO parent = comment.getParentId() == null ? null : commentMap.get(comment.getParentId());
            if (parent == null || parent == current) {
                roots.add(current);
            } else {
                parent.getReplies().add(current);
            }
        }
        Set<String> reachable = new LinkedHashSet<>();
        List<CommentVO> pending = new ArrayList<>(roots);
        while (!pending.isEmpty()) {
            CommentVO current = pending.remove(pending.size() - 1);
            if (reachable.add(current.getId())) {
                pending.addAll(current.getReplies());
            }
        }
        // 历史脏数据可能存在环路，兜底平铺，确保已提交评论不会从响应中消失。
        for (ContentComment comment : allComments) {
            CommentVO current = commentMap.get(comment.getId());
            if (!reachable.contains(current.getId())) {
                roots.add(current);
                pending.add(current);
                while (!pending.isEmpty()) {
                    CommentVO child = pending.remove(pending.size() - 1);
                    if (reachable.add(child.getId())) {
                        pending.addAll(child.getReplies());
                    }
                }
            }
        }
        return roots;
    }

    private CommentVO toVO(ContentComment c, Map<Long, SysUser> userMap, boolean withReplies) {
        SysUser author = userMap.get(c.getAuthorId());
        SysUser replyTo = c.getReplyToUserId() == null ? null : userMap.get(c.getReplyToUserId());
        return CommentVO.builder()
                .id(c.getId())
                .parentId(c.getParentId())
                .authorId(c.getAuthorId())
                .authorName(author == null ? "" : author.getDisplayName())
                .authorAvatar(author == null ? "" : author.getAvatar())
                .replyToUserId(c.getReplyToUserId())
                .replyToUserName(replyTo == null ? null : replyTo.getDisplayName())
                .content(c.getContent())
                .likeCount(c.getLikeCount())
                .createdAt(c.getCreatedAt())
                .replies(withReplies ? new ArrayList<>() : Collections.emptyList())
                .build();
    }

    private boolean canManageDocument(StudyDocument doc, AuthenticatedUser principal) {
        if (principal == null) {
            return false;
        }
        if (doc.getAuthorId().equals(principal.getUserId())) {
            return true;
        }
        return principal.getRoles() != null && principal.getRoles().contains(RolePolicy.ADMIN);
    }
}
