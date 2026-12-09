package com.studyhub.app.service;

import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.NotificationConstants;

import com.studyhub.app.dto.comment.CommentVO;
import com.studyhub.app.dto.comment.CreateCommentRequest;
import com.studyhub.app.dto.notification.UnreadCountVO;
import com.studyhub.app.service.impl.CommentServiceImpl;
import com.studyhub.app.service.impl.NotificationServiceImpl;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.CommentTargetType;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.domain.model.ContentComment;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.model.UserNotification;
import com.studyhub.domain.port.CommentRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.NotificationRepository;
import com.studyhub.domain.port.TopicRepository;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.domain.event.DomainEventPublisher;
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
import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CommentAndNotificationServiceTest {

    @Mock
    private CommentRepository commentRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private TopicRepository topicRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private DomainEventPublisher domainEventPublisher;

    private NotificationService notificationService;
    private CommentService commentService;

    @BeforeEach
    void setUp() {
        notificationService = new NotificationServiceImpl(notificationRepository, userRepository, domainEventPublisher);
        commentService = new CommentServiceImpl(commentRepository, documentRepository, topicRepository, userRepository, notificationService, mock(DomainEventPublisher.class));
    }

    @Test
    void listDocumentCommentsBuildsNestedReplies() {
        StudyDocument doc = StudyDocument.builder()
                .id("doc-1")
                .authorId(101L)
                .status(DocStatus.PUBLISHED.getCode())
                .build();
        ContentComment parent = ContentComment.builder()
                .id("cmt-1")
                .targetType(CommentTargetType.DOCUMENT.getCode())
                .targetId("doc-1")
                .authorId(102L)
                .content("主评论")
                .likeCount(0)
                .isDeleted(false)
                .createdAt(LocalDateTime.now())
                .build();
        ContentComment reply = ContentComment.builder()
                .id("cmt-2")
                .targetType(CommentTargetType.DOCUMENT.getCode())
                .targetId("doc-1")
                .parentId("cmt-1")
                .replyToUserId(102L)
                .authorId(101L)
                .content("楼中楼回复")
                .likeCount(0)
                .isDeleted(false)
                .createdAt(LocalDateTime.now())
                .build();

        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(doc));
        when(commentRepository.listByTarget(CommentTargetType.DOCUMENT.getCode(), "doc-1"))
                .thenReturn(List.of(parent, reply));
        when(userRepository.findByIds(Set.of(102L, 101L))).thenReturn(List.of(
                SysUser.builder().id(101L).displayName("林致远").avatar("a1").build(),
                SysUser.builder().id(102L).displayName("陈小墨").avatar("a2").build()
        ));

        List<CommentVO> result = commentService.listDocumentComments("doc-1", null);

        assertEquals(1, result.size());
        assertEquals(1, result.get(0).getReplies().size());
        assertEquals("陈小墨", result.get(0).getReplies().get(0).getReplyToUserName());
    }

    @Test
    void createDocumentCommentIncrementsCountAndSendsNotification() {
        StudyDocument doc = StudyDocument.builder()
                .id("doc-1")
                .authorId(101L)
                .title("Spring Boot 3 实战")
                .status(DocStatus.PUBLISHED.getCode())
                .build();
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(doc));
        when(userRepository.findById(102L)).thenReturn(Optional.of(
                SysUser.builder().id(102L).status(UserStatus.ACTIVE.getCode()).build()));
        when(userRepository.findByIds(Set.of(102L))).thenReturn(List.of(
                SysUser.builder().id(102L).displayName("陈小墨").avatar("a2").build()
        ));

        AuthenticatedUser actor = new TestAuthenticatedUser(102L, "chen", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.MEMBER), List.of());
        CreateCommentRequest req = new CreateCommentRequest();
        req.setContent("写得非常清晰！");

        CommentVO vo = commentService.createDocumentComment(actor, "doc-1", req);

        assertEquals("写得非常清晰！", vo.getContent());
        verify(commentRepository).insert(any(ContentComment.class));
        verify(documentRepository).adjustCommentCount("doc-1", 1);
        verify(notificationRepository).insertIgnore(any(UserNotification.class));
    }

    @Test
    void sendNotificationSkipsSelfActor() {
        notificationService.sendNotification(
                101L, 101L, NotificationCategory.INTERACTION, NotificationConstants.EVENT_DOC_COMMENT, "title", "preview", "/docs/1", null);
        verify(notificationRepository, never()).insertIgnore(any());
        verifyNoInteractions(domainEventPublisher);
    }

    @Test
    void deleteCommentBlocksNonAuthorNonAdmin() {
        ContentComment comment = ContentComment.builder()
                .id("cmt-1")
                .targetType(CommentTargetType.DOCUMENT.getCode())
                .targetId("doc-1")
                .authorId(102L)
                .isDeleted(false)
                .build();
        when(commentRepository.findById("cmt-1")).thenReturn(Optional.of(comment));

        AuthenticatedUser other = new TestAuthenticatedUser(999L, "other", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.MEMBER), List.of());
        BizException ex = assertThrows(BizException.class, () -> commentService.deleteComment(other, "cmt-1"));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void staleDeleteDoesNotDecrementCountTwice() {
        var comment = ContentComment.builder().id("cmt-1").targetId("doc-1")
                .targetType(CommentTargetType.DOCUMENT.getCode()).authorId(102L).isDeleted(false).build();
        when(commentRepository.findById("cmt-1")).thenReturn(Optional.of(comment));
        when(commentRepository.softDelete("cmt-1")).thenReturn(1, 0);
        var author = new TestAuthenticatedUser(102L, "author", "jti", Instant.now().plusSeconds(60),
                List.of(RolePolicy.MEMBER), List.of());

        commentService.deleteComment(author, "cmt-1");
        BizException rejected = assertThrows(BizException.class, () -> commentService.deleteComment(author, "cmt-1"));

        assertEquals(ErrorCode.NOT_FOUND, rejected.getErrorCode());
        verify(documentRepository).adjustCommentCount("doc-1", -1);
    }

    @Test
    void getUnreadCountAggregatesAllCategories() {
        when(notificationRepository.countUnreadTotal(101L)).thenReturn(5L);
        when(notificationRepository.countUnreadGroupByCategory(101L)).thenReturn(Map.of(
                NotificationCategory.INTERACTION.getCode(), 3L,
                NotificationCategory.LIKE.getCode(), 2L
        ));

        UnreadCountVO vo = notificationService.getUnreadCount(101L);

        assertEquals(5L, vo.getTotal());
        assertEquals(3L, vo.getByCategory().get("INTERACTION"));
        assertEquals(2L, vo.getByCategory().get("LIKE"));
        assertEquals(0L, vo.getByCategory().get("SYSTEM"));
    }
}
