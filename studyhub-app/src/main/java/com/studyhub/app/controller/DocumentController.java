package com.studyhub.app.controller;

import com.studyhub.app.dto.doc.DocumentDetailVO;
import com.studyhub.app.dto.doc.DocumentListItemVO;
import com.studyhub.app.dto.doc.DocumentQueryRequest;
import com.studyhub.app.dto.doc.DocumentRevisionDetailVO;
import com.studyhub.app.dto.doc.DocumentRevisionSummaryVO;
import com.studyhub.app.dto.doc.ReactionStateVO;
import com.studyhub.app.dto.doc.SaveDocumentRequest;
import com.studyhub.app.service.DocumentService;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识库文档与互动接口。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentService documentService;

    @GetMapping("/documents")
    public Result<PageResult<DocumentListItemVO>> listDocuments(DocumentQueryRequest query,
                                                              @AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(documentService.listDocuments(query, principal));
    }

    @GetMapping("/users/me/drafts")
    @PreAuthorize(RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN)
    public Result<PageResult<DocumentListItemVO>> listMyDrafts(@AuthenticationPrincipal AuthenticatedUser principal,
                                                             PageQuery pageQuery) {
        return Result.ok(documentService.listMyDrafts(principal.getUserId(), pageQuery));
    }

    @GetMapping("/documents/{docId}")
    public Result<DocumentDetailVO> getDocumentDetail(@PathVariable String docId,
                                                      @AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(documentService.getDocumentDetail(docId, principal));
    }

    @PostMapping("/documents")
    @PreAuthorize(RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN)
    public Result<DocumentDetailVO> createDocument(@AuthenticationPrincipal AuthenticatedUser principal,
                                                   @Valid @RequestBody SaveDocumentRequest request) {
        return Result.ok(documentService.createDocument(principal, request));
    }

    @PutMapping("/documents/{docId}")
    @PreAuthorize(RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN)
    public Result<DocumentDetailVO> updateDocument(@AuthenticationPrincipal AuthenticatedUser principal,
                                                   @PathVariable String docId,
                                                   @Valid @RequestBody SaveDocumentRequest request) {
        return Result.ok(documentService.updateDocument(principal, docId, request));
    }

    /** 分页查询文档的历史版本。 */
    @GetMapping("/documents/{docId}/revisions")
    @PreAuthorize(RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN)
    @Operation(summary = "查询文档版本历史", description = "仅文档作者及管理员可查看。")
    public Result<PageResult<DocumentRevisionSummaryVO>> listRevisions(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String docId, @ParameterObject PageQuery query) {
        return Result.ok(documentService.listRevisions(principal, docId, query));
    }

    /** 读取一个历史版本的标题、摘要、分类、标签和正文。 */
    @GetMapping("/documents/{docId}/revisions/{revision}")
    @PreAuthorize(RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN)
    @Operation(summary = "查看历史版本", description = "仅文档作者及管理员可查看。")
    public Result<DocumentRevisionDetailVO> getRevision(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String docId, @PathVariable long revision) {
        return Result.ok(documentService.getRevision(principal, docId, revision));
    }

    /** 将选中的历史版本复制到独立草稿。 */
    @PostMapping("/documents/{docId}/revisions/{revision}/restore")
    @PreAuthorize(RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN)
    @Operation(summary = "恢复历史版本为草稿", description = "创建一篇私有草稿，附件不随草稿复制。")
    public Result<DocumentDetailVO> restoreRevision(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String docId, @PathVariable long revision) {
        return Result.ok(documentService.restoreRevision(principal, docId, revision));
    }

    @DeleteMapping("/documents/{docId}")
    @PreAuthorize(RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN)
    public Result<Void> deleteDocument(@AuthenticationPrincipal AuthenticatedUser principal,
                                       @PathVariable String docId) {
        documentService.deleteDocument(principal, docId);
        return Result.ok();
    }

    @PutMapping("/documents/{docId}/like")
    public Result<ReactionStateVO> likeDocument(@AuthenticationPrincipal AuthenticatedUser principal,
                                                @PathVariable String docId) {
        return Result.ok(documentService.likeDocument(principal.getUserId(), docId));
    }

    @DeleteMapping("/documents/{docId}/like")
    public Result<ReactionStateVO> unlikeDocument(@AuthenticationPrincipal AuthenticatedUser principal,
                                                  @PathVariable String docId) {
        return Result.ok(documentService.unlikeDocument(principal.getUserId(), docId));
    }

    @PutMapping("/documents/{docId}/save")
    public Result<ReactionStateVO> saveDocument(@AuthenticationPrincipal AuthenticatedUser principal,
                                                @PathVariable String docId) {
        return Result.ok(documentService.saveDocument(principal.getUserId(), docId));
    }

    @DeleteMapping("/documents/{docId}/save")
    public Result<ReactionStateVO> unsaveDocument(@AuthenticationPrincipal AuthenticatedUser principal,
                                                  @PathVariable String docId) {
        return Result.ok(documentService.unsaveDocument(principal.getUserId(), docId));
    }
}
