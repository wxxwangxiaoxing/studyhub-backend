package com.studyhub.app.controller;

import com.studyhub.app.dto.comment.CommentVO;
import com.studyhub.app.dto.comment.CreateCommentRequest;
import com.studyhub.app.service.CommentService;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 评论与嵌套回复接口。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CommentController {

    private final CommentService commentService;

    @GetMapping("/documents/{docId}/comments")
    public Result<List<CommentVO>> listDocumentComments(@PathVariable String docId,
                                                        @AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(commentService.listDocumentComments(docId, principal));
    }

    @PostMapping("/documents/{docId}/comments")
    public Result<CommentVO> createDocumentComment(@AuthenticationPrincipal AuthenticatedUser principal,
                                                   @PathVariable String docId,
                                                   @Valid @RequestBody CreateCommentRequest request) {
        return Result.ok(commentService.createDocumentComment(principal, docId, request));
    }

    @GetMapping("/topics/{topicId}/comments")
    public Result<List<CommentVO>> listTopicComments(@PathVariable String topicId) {
        return Result.ok(commentService.listTopicComments(topicId));
    }

    @PostMapping("/topics/{topicId}/comments")
    public Result<CommentVO> createTopicComment(@AuthenticationPrincipal AuthenticatedUser principal,
                                                @PathVariable String topicId,
                                                @Valid @RequestBody CreateCommentRequest request) {
        return Result.ok(commentService.createTopicComment(principal, topicId, request));
    }

    @DeleteMapping("/comments/{commentId}")
    public Result<Void> deleteComment(@AuthenticationPrincipal AuthenticatedUser principal,
                                      @PathVariable String commentId) {
        commentService.deleteComment(principal, commentId);
        return Result.ok();
    }
}
