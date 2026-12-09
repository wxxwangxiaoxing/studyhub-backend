package com.studyhub.app.service;

import com.studyhub.app.dto.comment.CommentVO;
import com.studyhub.app.dto.comment.CreateCommentRequest;
import com.studyhub.common.auth.AuthenticatedUser;

import java.util.List;

/**
 * 评论服务接口。
 */
public interface CommentService {

    List<CommentVO> listDocumentComments(String docId, AuthenticatedUser currentUser);

    CommentVO createDocumentComment(AuthenticatedUser principal, String docId, CreateCommentRequest request);

    List<CommentVO> listTopicComments(String topicId);

    CommentVO createTopicComment(AuthenticatedUser principal, String topicId, CreateCommentRequest request);

    void deleteComment(AuthenticatedUser principal, String commentId);
}
