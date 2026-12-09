package com.studyhub.infra.repository;

import com.studyhub.domain.enums.CreatorApplicationStatus;
import com.studyhub.domain.model.CreatorApplication;
import com.studyhub.domain.port.CreatorApplicationRepository;
import com.studyhub.infra.mapper.CreatorApplicationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 创作者申请仓储 MyBatis 适配器。
 */
@Repository
@RequiredArgsConstructor
public class CreatorApplicationRepositoryImpl implements CreatorApplicationRepository {

    private final CreatorApplicationMapper mapper;

    @Override
    public void insert(CreatorApplication application) {
        mapper.insert(application);
    }

    @Override
    public CreatorApplication selectById(Long id) {
        return mapper.selectById(id);
    }

    @Override
    public CreatorApplication selectByIdForUpdate(Long id) {
        return mapper.selectByIdForUpdate(id);
    }

    @Override
    public CreatorApplication selectLatestByUserId(Long userId) {
        return mapper.selectLatestByUserId(userId);
    }

    @Override
    public CreatorApplication selectPendingByUserId(Long userId) {
        return mapper.selectPendingByUserId(userId, CreatorApplicationStatus.PENDING);
    }

    @Override
    public List<CreatorApplication> selectAll(CreatorApplicationStatus status) {
        return mapper.selectAll(status);
    }

    @Override
    public int updateReview(CreatorApplication application) {
        return mapper.updateReview(application);
    }

    @Override
    public int countPublishedDocsByUser(Long userId) {
        return mapper.countPublishedDocsByUser(userId);
    }

    @Override
    public int sumPublishedDocLikesByUser(Long userId) {
        return mapper.sumPublishedDocLikesByUser(userId);
    }
}
