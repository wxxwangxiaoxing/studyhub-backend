package com.studyhub.app.service;

import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.DictConstants;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.circle.CircleJoinRequestVO;
import com.studyhub.app.dto.circle.CircleQueryRequest;
import com.studyhub.app.dto.circle.CircleVO;
import com.studyhub.app.dto.circle.CreateCircleRequest;
import com.studyhub.app.dto.circle.CreateTopicRequest;
import com.studyhub.app.dto.circle.JoinRequestBody;
import com.studyhub.app.dto.circle.ModerateTopicRequest;
import com.studyhub.app.dto.circle.ReviewJoinRequest;
import com.studyhub.app.dto.circle.TopicVO;
import com.studyhub.app.dto.circle.UpdateCirclePolicyRequest;
import com.studyhub.app.service.impl.CircleServiceImpl;
import com.studyhub.app.service.impl.TopicServiceImpl;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.enums.CircleJoinPolicy;
import com.studyhub.domain.enums.CircleJoinStatus;
import com.studyhub.domain.enums.CircleStatus;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.enums.TopicKind;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.domain.model.CircleJoinRequest;
import com.studyhub.domain.model.CircleTopic;
import com.studyhub.domain.model.StudyCircle;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.CircleRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.TopicRepository;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.domain.event.DomainEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CircleAndTopicServiceTest {

    @Mock
    private CircleRepository circleRepository;
    @Mock
    private TopicRepository topicRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NotificationService notificationService;
    @Mock
    private DictService dictService;

    private CircleService circleService;
    private TopicService topicService;

    @Mock
    private com.studyhub.domain.port.CommentRepository commentRepository;

    @Test
    void reportedTopicRemovalCleansCommentsBeforeDeletingTopic() {
        var topic = CircleTopic.builder().id("top-1").circleId("cir-1").build();
        when(topicRepository.findByIdForUpdate("top-1")).thenReturn(Optional.of(topic), Optional.empty());

        assertTrue(topicService.removeReportedTopic("top-1").isPresent());
        assertTrue(topicService.removeReportedTopic("top-1").isEmpty());

        var ordered = inOrder(topicRepository, commentRepository, circleRepository);
        ordered.verify(topicRepository).findByIdForUpdate("top-1");
        ordered.verify(commentRepository).softDeleteByTarget(
                com.studyhub.domain.enums.CommentTargetType.TOPIC.getCode(), "top-1");
        ordered.verify(topicRepository).deleteById("top-1");
        ordered.verify(circleRepository).adjustTopicCount("cir-1", -1);
        verify(circleRepository).adjustTopicCount("cir-1", -1);
    }

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper();
        circleService = new CircleServiceImpl(circleRepository, userRepository, notificationService, mapper, dictService);
        topicService = new TopicServiceImpl(topicRepository, commentRepository, circleRepository, documentRepository, userRepository,
                notificationService, mapper, mock(DomainEventPublisher.class));
    }

    @Test
    void createCircleInsertsWithOwner() {
        AuthenticatedUser creator = new TestAuthenticatedUser(101L, "lin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.AUTHOR), List.of());
        when(userRepository.findById(101L)).thenReturn(Optional.of(SysUser.builder().id(101L).displayName("林致远").build()));

        CreateCircleRequest req = new CreateCircleRequest();
        req.setName("AI 工程实战");
        req.setCategory("AI 工程");
        req.setJoinPolicy("APPROVAL");
        req.setRules(List.of("禁止广告"));
        when(dictService.listActiveLabelsByType(DictConstants.DOC_CATEGORY)).thenReturn(List.of("AI 工程", "后端架构"));

        CircleVO vo = circleService.createCircle(creator, req);

        assertEquals("APPROVAL", vo.getJoinPolicy());
        assertTrue(vo.getJoined());
        verify(circleRepository).insertCircleWithOwner(any(StudyCircle.class));
    }

    @Test
    void joinedOnlyListUsesMembershipFilterAndStillIncludesPendingFlags() {
        AuthenticatedUser member = new TestAuthenticatedUser(102L, "mo", "jti", Instant.now().plusSeconds(60),
                List.of(RolePolicy.MEMBER), List.of());
        CircleQueryRequest query = new CircleQueryRequest();
        query.setJoinedOnly(true);
        StudyCircle circle = StudyCircle.builder().id("cir-1").ownerId(101L)
                .status(CircleStatus.ACTIVE.getCode()).joinPolicy(CircleJoinPolicy.PUBLIC.getCode()).build();
        when(circleRepository.pageCircles(null, null, 102L, query))
                .thenReturn(PageResult.of(List.of(circle), 1, 1, 10));
        when(circleRepository.findPendingCircleIds(102L, List.of("cir-1"))).thenReturn(Set.of("cir-1"));

        CircleVO item = circleService.listCircles(query, member).getItems().get(0);

        assertTrue(item.getJoined());
        assertTrue(item.getHasPendingRequest());
        verify(circleRepository, never()).findJoinedCircleIds(any(), any());
    }

    @Test
    void joinApprovalCircleThrowsConflict() {
        StudyCircle circle = StudyCircle.builder()
                .id("cir-1")
                .joinPolicy(CircleJoinPolicy.APPROVAL.getCode())
                .status(CircleStatus.ACTIVE.getCode())
                .build();
        when(circleRepository.findByIdForUpdate("cir-1")).thenReturn(Optional.of(circle));

        BizException ex = assertThrows(BizException.class, () -> circleService.joinCircle(102L, "cir-1"));
        assertEquals(ErrorCode.CONFLICT, ex.getErrorCode());
    }

    @Test
    void updatePolicyLocksCircleAndReturnsUpdatedDetailWithoutReloadingIt() {
        AuthenticatedUser owner = new TestAuthenticatedUser(101L, "lin", "jti", Instant.now().plusSeconds(60),
                List.of(RolePolicy.AUTHOR), List.of());
        StudyCircle circle = StudyCircle.builder().id("cir-1").ownerId(101L)
                .status(CircleStatus.ACTIVE.getCode()).joinPolicy(CircleJoinPolicy.PUBLIC.getCode()).build();
        when(circleRepository.findByIdForUpdate("cir-1")).thenReturn(Optional.of(circle));
        when(circleRepository.isMember("cir-1", 101L)).thenReturn(true);
        UpdateCirclePolicyRequest request = new UpdateCirclePolicyRequest();
        request.setJoinPolicy("APPROVAL");

        CircleVO result = circleService.updatePolicy(owner, "cir-1", request);

        assertEquals("APPROVAL", result.getJoinPolicy());
        assertTrue(result.getJoined());
        var calls = inOrder(circleRepository);
        calls.verify(circleRepository).findByIdForUpdate("cir-1");
        calls.verify(circleRepository).updateJoinPolicy("cir-1", CircleJoinPolicy.APPROVAL.getCode());
        verify(circleRepository, never()).findById("cir-1");
    }

    @Test
    void submitAndApproveJoinRequestSendsNotifications() {
        StudyCircle circle = StudyCircle.builder()
                .id("cir-1")
                .name("AI 工程实战")
                .ownerId(101L)
                .joinPolicy(CircleJoinPolicy.APPROVAL.getCode())
                .status(CircleStatus.ACTIVE.getCode())
                .build();
        when(circleRepository.findByIdForUpdate("cir-1")).thenReturn(Optional.of(circle));
        when(circleRepository.isMember("cir-1", 102L)).thenReturn(false);
        when(circleRepository.findPendingRequest("cir-1", 102L)).thenReturn(Optional.empty());
        when(userRepository.findById(102L)).thenReturn(Optional.of(SysUser.builder().id(102L).displayName("陈小墨").avatar("").build()));

        JoinRequestBody body = new JoinRequestBody();
        body.setReason("想学习 RAG");
        CircleJoinRequestVO reqVO = circleService.submitJoinRequest(102L, "cir-1", body);

        assertEquals("PENDING", reqVO.getStatus());
        verify(circleRepository).insertJoinRequest(any(CircleJoinRequest.class));
        verify(notificationService).sendNotification(eq(101L), eq(102L), eq(NotificationCategory.CIRCLE), any(), any(), any(), any(), any());

        CircleJoinRequest stored = CircleJoinRequest.builder()
                .id(reqVO.getId())
                .circleId("cir-1")
                .applicantId(102L)
                .status(CircleJoinStatus.PENDING.getCode())
                .build();
        when(circleRepository.findJoinRequestByIdForUpdate(reqVO.getId())).thenReturn(Optional.of(stored));

        AuthenticatedUser owner = new TestAuthenticatedUser(101L, "lin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.AUTHOR), List.of());
        ReviewJoinRequest review = new ReviewJoinRequest();
        review.setApproved(true);
        when(circleRepository.reviewJoinRequest(eq(reqVO.getId()), eq(CircleJoinStatus.APPROVED.getCode()), eq(101L), any(), any(), eq(true)))
                .thenReturn(1);
        circleService.reviewJoinRequest(owner, "cir-1", reqVO.getId(), review);

        verify(circleRepository).reviewJoinRequest(eq(reqVO.getId()), eq(CircleJoinStatus.APPROVED.getCode()), eq(101L), any(), any(), eq(true));
        verify(notificationService).sendNotification(eq(102L), eq(101L), eq(NotificationCategory.CIRCLE), any(), any(), any(), any(), any());
    }

    @Test
    void createTopicBlocksNonMemberAndMutedUser() {
        StudyCircle circle = StudyCircle.builder().id("cir-1").status(CircleStatus.ACTIVE.getCode()).build();
        when(circleRepository.findById("cir-1")).thenReturn(Optional.of(circle));
        when(circleRepository.isMember("cir-1", 102L)).thenReturn(false);

        AuthenticatedUser member = new TestAuthenticatedUser(102L, "chen", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.MEMBER), List.of());
        CreateTopicRequest req = new CreateTopicRequest();
        req.setKind("QUESTION");
        req.setTitle("问题标题");
        req.setContentMd("内容");

        BizException nonMemberEx = assertThrows(BizException.class, () -> topicService.createTopic(member, "cir-1", req));
        assertEquals(ErrorCode.FORBIDDEN, nonMemberEx.getErrorCode());

        when(circleRepository.isMember("cir-1", 102L)).thenReturn(true);
        when(userRepository.findById(102L)).thenReturn(Optional.of(SysUser.builder().id(102L).status(UserStatus.MUTED.getCode()).build()));

        BizException mutedEx = assertThrows(BizException.class, () -> topicService.createTopic(member, "cir-1", req));
        assertEquals(ErrorCode.FORBIDDEN, mutedEx.getErrorCode());
    }

    @Test
    void moderateTopicUpdatesPinAndEssence() {
        CircleTopic topic = CircleTopic.builder()
                .id("top-1")
                .circleId("cir-1")
                .authorId(102L)
                .kind(TopicKind.SHARE.getCode())
                .title("分享")
                .isPinned(false)
                .isEssence(false)
                .build();
        StudyCircle circle = StudyCircle.builder().id("cir-1").name("圈子").ownerId(101L).build();
        when(topicRepository.findById("top-1")).thenReturn(Optional.of(topic));
        when(circleRepository.findById("cir-1")).thenReturn(Optional.of(circle));
        when(userRepository.findById(102L)).thenReturn(Optional.of(SysUser.builder().id(102L).displayName("陈小墨").build()));

        AuthenticatedUser owner = new TestAuthenticatedUser(101L, "lin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.AUTHOR), List.of());
        ModerateTopicRequest req = new ModerateTopicRequest();
        req.setIsPinned(true);
        req.setIsEssence(true);

        TopicVO vo = topicService.moderateTopic(owner, "top-1", req);

        assertTrue(vo.getIsPinned());
        assertTrue(vo.getIsEssence());
        verify(topicRepository).updateModeration("top-1", true, true);
        verify(notificationService).sendNotification(eq(102L), eq(101L), eq(NotificationCategory.CIRCLE), any(), any(), any(), any(), any());
    }
}
