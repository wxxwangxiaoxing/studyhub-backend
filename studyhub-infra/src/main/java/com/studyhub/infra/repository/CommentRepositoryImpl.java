package com.studyhub.infra.repository;

import com.studyhub.domain.model.ContentComment;
import com.studyhub.domain.port.CommentRepository;
import com.studyhub.infra.mapper.ContentCommentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class CommentRepositoryImpl implements CommentRepository {

    private final ContentCommentMapper contentCommentMapper;

    @Override
    public List<ContentComment> listByTarget(int targetType, String targetId) {
        return contentCommentMapper.selectByTarget(targetType, targetId);
    }

    @Override
    public List<ContentComment> listByTargets(int targetType, Collection<String> targetIds) {
        if (targetIds == null || targetIds.isEmpty()) {
            return List.of();
        }
        return contentCommentMapper.selectByTargets(targetType, targetIds);
    }

    @Override
    public Optional<ContentComment> findById(String id) {
        return Optional.ofNullable(contentCommentMapper.selectById(id));
    }

    @Override
    public void insert(ContentComment comment) {
        contentCommentMapper.insert(comment);
    }

    @Override
    public int softDelete(String id) {
        return contentCommentMapper.softDelete(id);
    }

    @Override
    public void softDeleteByTarget(int targetType, String targetId) {
        contentCommentMapper.softDeleteByTarget(targetType, targetId);
    }
}
