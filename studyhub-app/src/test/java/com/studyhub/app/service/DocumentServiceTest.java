package com.studyhub.app.service;

import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.DictConstants;

import com.studyhub.domain.port.AttachmentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.doc.DocumentDetailVO;
import com.studyhub.app.dto.doc.DocumentListItemVO;
import com.studyhub.app.dto.doc.DocumentQueryRequest;
import com.studyhub.app.dto.doc.ReactionStateVO;
import com.studyhub.app.dto.doc.SaveDocumentRequest;
import com.studyhub.app.service.impl.DocumentServiceImpl;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.DocumentSummarySource;
import com.studyhub.domain.enums.ReactionType;
import com.studyhub.domain.event.DocumentPublishedEvent;
import com.studyhub.domain.event.DomainEventPublisher;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.model.DocumentRevision;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.AiSummaryRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.DocumentRevisionRepository;
import com.studyhub.domain.port.DocumentRevisionRepository.Origin;
import com.studyhub.domain.port.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private AttachmentRepository attachmentRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private DomainEventPublisher domainEventPublisher;
    @Mock
    private RagRetrievalService ragRetrievalService;
    @Mock
    private DictService dictService;
    @Mock
    private AiSummaryRepository aiSummaryRepository;
    @Mock
    private DocumentRevisionRepository revisions;
    @Mock
    private DocumentTrashService trash;

    private DocumentService documentService;

    @BeforeEach
    void setUp() {
        documentService = new DocumentServiceImpl(
                documentRepository,
                attachmentRepository,
                userRepository,
                domainEventPublisher,
                new ObjectMapper(),
                ragRetrievalService,
                dictService,
                aiSummaryRepository,
                revisions,
                trash
        );
    }

    @Test
    void listDocumentsMapsAuthorsAndUserReactions() {
        StudyDocument doc = StudyDocument.builder()
                .id("doc-1")
                .authorId(101L)
                .title("Spring Boot 3 实战")
                .summary("摘要")
                .category("后端架构")
                .tagsJson("[\"Java\",\"Spring\"]")
                .status(DocStatus.PUBLISHED.getCode())
                .aiIndexed(true)
                .viewCount(100)
                .likeCount(12)
                .commentCount(2)
                .updatedAt(LocalDateTime.now())
                .build();
        when(documentRepository.pageDocuments(any(), any(), eq(DocStatus.PUBLISHED.getCode()),
                eq(null), eq("updated_at"), anyBoolean(), any()))
                .thenReturn(PageResult.of(List.of(doc), 1L, 1, 10));
        when(userRepository.findByIds(Set.of(101L))).thenReturn(List.of(
                SysUser.builder().id(101L).displayName("林致远").avatar("avatar.png").build()
        ));
        when(documentRepository.findReactedDocIds(eq(200L), anyList(), eq(ReactionType.LIKE.getCode())))
                .thenReturn(Set.of("doc-1"));
        when(documentRepository.findReactedDocIds(eq(200L), anyList(), eq(ReactionType.SAVE.getCode())))
                .thenReturn(Set.of());

        AuthenticatedUser user = new TestAuthenticatedUser(200L, "member", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.MEMBER), List.of());
        DocumentQueryRequest query = new DocumentQueryRequest();
        PageResult<DocumentListItemVO> result = documentService.listDocuments(query, user);

        assertEquals(1, result.getItems().size());
        assertEquals("林致远", result.getItems().get(0).getAuthorName());
        assertTrue(result.getItems().get(0).getIsLiked());
        assertFalse(result.getItems().get(0).getIsSaved());
    }

    @Test
    void getDocumentDetailBlocksDraftForNonAuthor() {
        StudyDocument draft = StudyDocument.builder()
                .id("doc-draft")
                .authorId(101L)
                .status(DocStatus.DRAFT.getCode())
                .build();
        when(documentRepository.findById("doc-draft")).thenReturn(Optional.of(draft));

        AuthenticatedUser otherUser = new TestAuthenticatedUser(202L, "other", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.MEMBER), List.of());
        BizException ex = assertThrows(BizException.class, () -> documentService.getDocumentDetail("doc-draft", otherUser));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void createPublishedDocumentGeneratesSummaryAndPublishesEvent() {
        AuthenticatedUser author = new TestAuthenticatedUser(101L, "lin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.AUTHOR), List.of());
        SaveDocumentRequest req = new SaveDocumentRequest();
        req.setTitle("MyBatis 规范");
        req.setCategory("数据库");
        req.setTags(List.of("MyBatis", "SQL"));
        req.setStatus("PUBLISHED");
        req.setContentMd("# 标题\n\n禁止使用 `${}` 拼接用户输入，统一使用 `#{}` 参数绑定。");
        when(dictService.listActiveLabelsByType(DictConstants.DOC_CATEGORY)).thenReturn(List.of("数据库", "后端架构"));

        doAnswer(inv -> {
            StudyDocument inserted = inv.getArgument(0);
            when(documentRepository.findById(inserted.getId())).thenReturn(Optional.of(inserted));
            return null;
        }).when(documentRepository).insert(any(StudyDocument.class));
        when(userRepository.findById(101L)).thenReturn(Optional.of(SysUser.builder().id(101L).displayName("林致远").avatar("").build()));
        when(documentRepository.hasReaction(any(), eq(101L), anyInt())).thenReturn(false);

        DocumentDetailVO vo = documentService.createDocument(author, req);

        assertEquals("PUBLISHED", vo.getStatus());
        assertTrue(vo.getSummary().contains("禁止使用"));
        ArgumentCaptor<StudyDocument> inserted = ArgumentCaptor.forClass(StudyDocument.class);
        verify(documentRepository).insert(inserted.capture());
        assertEquals(DocumentSummarySource.RULE.name(), inserted.getValue().getSummarySource());
        verify(revisions).capture(vo.getId(), 101L, Origin.SAVE);
        ArgumentCaptor<DocumentPublishedEvent> event = ArgumentCaptor.forClass(DocumentPublishedEvent.class);
        verify(domainEventPublisher).publish(event.capture());
        assertEquals(1L, event.getValue().version());
    }

    @Test
    void createDraftDoesNotPublishEvent() {
        AuthenticatedUser author = new TestAuthenticatedUser(101L, "lin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.AUTHOR), List.of());
        SaveDocumentRequest req = new SaveDocumentRequest();
        req.setTitle("草稿标题");
        req.setCategory("后端架构");
        req.setStatus("DRAFT");
        req.setSummary("手动摘要");
        req.setContentMd("草稿内容");
        when(dictService.listActiveLabelsByType(DictConstants.DOC_CATEGORY)).thenReturn(List.of("数据库", "后端架构"));

        doAnswer(inv -> {
            StudyDocument inserted = inv.getArgument(0);
            when(documentRepository.findById(inserted.getId())).thenReturn(Optional.of(inserted));
            return null;
        }).when(documentRepository).insert(any(StudyDocument.class));
        when(userRepository.findById(101L)).thenReturn(Optional.empty());

        DocumentDetailVO vo = documentService.createDocument(author, req);

        assertEquals("DRAFT", vo.getStatus());
        ArgumentCaptor<StudyDocument> inserted = ArgumentCaptor.forClass(StudyDocument.class);
        verify(documentRepository).insert(inserted.capture());
        assertEquals(DocumentSummarySource.MANUAL.name(), inserted.getValue().getSummarySource());
        verify(domainEventPublisher, never()).publish(any());
    }

    @Test
    void noOpSaveSkipsSnapshotButPublishingRecordsNewRevision() {
        AuthenticatedUser owner = new TestAuthenticatedUser(101L, "lin", "jti", Instant.now().plusSeconds(60),
                List.of(RolePolicy.AUTHOR), List.of());
        StudyDocument draft = StudyDocument.builder().id("doc-1").authorId(101L).title("笔记")
                .summary("摘要").summarySource(DocumentSummarySource.MANUAL.name()).category("数据库")
                .tagsJson("[]").contentMd("初稿").status(DocStatus.DRAFT.getCode()).version(1L).build();
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(draft));
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(draft));
        when(dictService.listActiveLabelsByType(DictConstants.DOC_CATEGORY)).thenReturn(List.of("数据库"));
        SaveDocumentRequest request = new SaveDocumentRequest();
        request.setTitle("笔记");
        request.setSummary("摘要");
        request.setCategory("数据库");
        request.setContentMd("初稿");
        request.setStatus("DRAFT");
        documentService.updateDocument(owner, "doc-1", request);
        verifyNoInteractions(revisions);

        request.setStatus("PUBLISHED");
        documentService.updateDocument(owner, "doc-1", request);
        verify(revisions).capture("doc-1", 101L, Origin.SAVE);
    }

    @Test
    void historyIsPrivateEvenWhenTheDocumentIsPublished() {
        StudyDocument published = StudyDocument.builder().id("doc-1").authorId(101L)
                .status(DocStatus.PUBLISHED.getCode()).build();
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(published));
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(published));
        AuthenticatedUser member = new TestAuthenticatedUser(202L, "x", "jti", Instant.now().plusSeconds(60),
                List.of(RolePolicy.MEMBER), List.of());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> documentService.listRevisions(member, "doc-1", new PageQuery())).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> documentService.getRevision(member, "doc-1", 1)).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> documentService.restoreRevision(member, "doc-1", 1)).getErrorCode());
        verifyNoInteractions(revisions);
    }

    @Test
    void restoreCopiesHistoricalContentIntoAnIndependentDraft() {
        StudyDocument original = StudyDocument.builder().id("doc-1").authorId(101L)
                .contentMd("公开新版").status(DocStatus.PUBLISHED.getCode()).build();
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(original));
        DocumentRevision revision = new DocumentRevision();
        revision.setTitle("历史标题");
        revision.setSummary("历史摘要");
        revision.setSummarySource(DocumentSummarySource.MANUAL.name());
        revision.setCategory("历史分类");
        revision.setTagsJson("[\"历史标签\"]");
        revision.setContentMd("旧内容");
        when(revisions.find("doc-1", 1)).thenReturn(Optional.of(revision));
        doAnswer(invocation -> {
            StudyDocument draft = invocation.getArgument(0);
            when(documentRepository.findById(draft.getId())).thenReturn(Optional.of(draft));
            return null;
        }).when(documentRepository).insert(any(StudyDocument.class));

        AuthenticatedUser admin = new TestAuthenticatedUser(202L, "admin", "jti", Instant.now().plusSeconds(60),
                List.of(RolePolicy.ADMIN), List.of());
        DocumentDetailVO restored = documentService.restoreRevision(admin, "doc-1", 1);

        assertNotEquals("doc-1", restored.getId());
        assertEquals("DRAFT", restored.getStatus());
        assertEquals(202L, restored.getAuthorId());
        assertEquals("旧内容", restored.getContentMd());
        assertEquals(List.of("历史标签"), restored.getTags());
        assertTrue(restored.getAttachments().isEmpty());
        assertEquals("公开新版", original.getContentMd());
        verify(documentRepository, never()).update(any());
        verify(revisions).capture(restored.getId(), 202L, Origin.RESTORE);
        verifyNoInteractions(domainEventPublisher);
    }

    @Test
    void likeDocumentDelegatesAndReturnsReactionState() {
        StudyDocument published = StudyDocument.builder()
                .id("doc-1")
                .status(DocStatus.PUBLISHED.getCode())
                .likeCount(10)
                .build();
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(published));
        when(documentRepository.hasReaction("doc-1", 200L, ReactionType.LIKE.getCode())).thenReturn(true);
        when(documentRepository.hasReaction("doc-1", 200L, ReactionType.SAVE.getCode())).thenReturn(false);

        ReactionStateVO state = documentService.likeDocument(200L, "doc-1");

        verify(documentRepository).addLike("doc-1", 200L);
        assertTrue(state.getIsLiked());
        assertFalse(state.getIsSaved());
        assertEquals(10, state.getLikeCount());
    }
}
