package com.studyhub.infra.mapper;

import com.studyhub.domain.model.ContentComment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface ContentCommentMapper {

    List<ContentComment> selectByTarget(@Param("targetType") int targetType,
                                        @Param("targetId") String targetId);

    List<ContentComment> selectByTargets(@Param("targetType") int targetType,
                                         @Param("targetIds") Collection<String> targetIds);

    ContentComment selectById(@Param("id") String id);

    void insert(ContentComment comment);

    int softDelete(@Param("id") String id);

    int softDeleteByTarget(@Param("targetType") int targetType, @Param("targetId") String targetId);
}
