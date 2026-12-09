package com.studyhub.infra.mapper;

import com.studyhub.domain.enums.CreatorApplicationStatus;
import com.studyhub.domain.model.CreatorApplication;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface CreatorApplicationMapper {

    void insert(CreatorApplication application);

    CreatorApplication selectById(@Param("id") Long id);

    CreatorApplication selectByIdForUpdate(@Param("id") Long id);

    CreatorApplication selectLatestByUserId(@Param("userId") Long userId);

    CreatorApplication selectPendingByUserId(@Param("userId") Long userId,
                                               @Param("status") CreatorApplicationStatus status);

    List<CreatorApplication> selectAll(@Param("status") CreatorApplicationStatus status);

    int updateReview(CreatorApplication application);

    int countPublishedDocsByUser(@Param("userId") Long userId);

    int sumPublishedDocLikesByUser(@Param("userId") Long userId);
}
