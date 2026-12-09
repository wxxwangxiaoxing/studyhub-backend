package com.studyhub.domain.port;

import com.studyhub.domain.model.ContentComment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 评论仓储接口。
 */
public interface CommentRepository {

    List<ContentComment> listByTarget(int targetType, String targetId);

    List<ContentComment> listByTargets(int targetType, Collection<String> targetIds);

    Optional<ContentComment> findById(String id);

    void insert(ContentComment comment);

    int softDelete(String id);

    void softDeleteByTarget(int targetType, String targetId);
}
