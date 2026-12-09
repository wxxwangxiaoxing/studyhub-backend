package com.studyhub.app.controller;

import com.studyhub.app.dto.doc.RestoredDocumentVO;
import com.studyhub.app.dto.doc.TrashedDocumentVO;
import com.studyhub.app.service.DocumentTrashService;
import com.studyhub.app.util.HttpServletRequestUtils;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "文档回收站")
public class DocumentTrashController {
    private final DocumentTrashService trash;

    /** 分页返回个人回收站。 */
    @GetMapping("/users/me/trash/documents")
    @PreAuthorize(RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN)
    @Operation(summary = "查询个人文档回收站")
    public Result<PageResult<TrashedDocumentVO>> listMine(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user, @ParameterObject PageQuery query) {
        return Result.ok(trash.list(user, false, query));
    }

    /** 恢复本人回收站中的有效文档。 */
    @PostMapping("/documents/{docId}/restore")
    @PreAuthorize(RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN)
    @Operation(summary = "恢复本人文档")
    public Result<RestoredDocumentVO> restoreMine(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String docId, HttpServletRequest request) {
        return Result.ok(trash.restore(user, docId, false, HttpServletRequestUtils.resolveClientIp(request)));
    }

    /** 关闭本人文档的恢复资格并安排永久清理。 */
    @DeleteMapping("/users/me/trash/documents/{docId}")
    @PreAuthorize(RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN)
    @Operation(summary = "永久删除本人回收站文档")
    public Result<Void> purgeMine(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user,
                                  @PathVariable String docId, HttpServletRequest request) {
        trash.requestPurge(user, docId, false, HttpServletRequestUtils.resolveClientIp(request));
        return Result.ok();
    }

    /** 为管理端分页返回全站回收站元数据。 */
    @GetMapping("/admin/trash/documents")
    @PreAuthorize(RolePolicy.HAS_ADMIN)
    @Operation(summary = "查询全站文档回收站")
    public Result<PageResult<TrashedDocumentVO>> listAll(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user, @ParameterObject PageQuery query) {
        return Result.ok(trash.list(user, true, query));
    }

    /** 管理员恢复文档，下架文档保留治理状态。 */
    @PostMapping("/admin/trash/documents/{docId}/restore")
    @PreAuthorize(RolePolicy.HAS_ADMIN)
    @Operation(summary = "管理端恢复文档")
    public Result<RestoredDocumentVO> restoreAsAdmin(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String docId, HttpServletRequest request) {
        return Result.ok(trash.restore(user, docId, true, HttpServletRequestUtils.resolveClientIp(request)));
    }

    /** 管理员安排永久清理并写入审计。 */
    @DeleteMapping("/admin/trash/documents/{docId}")
    @PreAuthorize(RolePolicy.HAS_ADMIN)
    @Operation(summary = "管理端永久删除回收站文档")
    public Result<Void> purgeAsAdmin(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user,
                                     @PathVariable String docId, HttpServletRequest request) {
        trash.requestPurge(user, docId, true, HttpServletRequestUtils.resolveClientIp(request));
        return Result.ok();
    }
}
