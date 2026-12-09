package com.studyhub.domain.port;

import com.studyhub.domain.enums.CreatorApplicationStatus;
import com.studyhub.domain.model.CreatorApplication;

import java.util.List;

/**
 * 创作者申请数据访问端口。
 */
public interface CreatorApplicationRepository {

    void insert(CreatorApplication application);

    CreatorApplication selectById(Long id);

    CreatorApplication selectByIdForUpdate(Long id);

    CreatorApplication selectLatestByUserId(Long userId);

    CreatorApplication selectPendingByUserId(Long userId);

    List<CreatorApplication> selectAll(CreatorApplicationStatus status);

    int updateReview(CreatorApplication application);

    int countPublishedDocsByUser(Long userId);

    int sumPublishedDocLikesByUser(Long userId);
}
