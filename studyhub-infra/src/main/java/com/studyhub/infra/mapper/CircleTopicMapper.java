package com.studyhub.infra.mapper;

import com.studyhub.domain.model.CircleTopic;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface CircleTopicMapper {

    long countTopics(@Param("circleId") String circleId,
                     @Param("kind") Integer kind,
                     @Param("essenceOnly") boolean essenceOnly);

    List<CircleTopic> selectTopics(@Param("circleId") String circleId,
                                   @Param("kind") Integer kind,
                                   @Param("essenceOnly") boolean essenceOnly,
                                   @Param("offset") int offset,
                                   @Param("limit") int limit);

    List<CircleTopic> selectByCircle(@Param("circleId") String circleId);

    CircleTopic selectById(@Param("id") String id);

    void insert(CircleTopic topic);

    void updateModeration(@Param("id") String id,
                          @Param("isPinned") boolean isPinned,
                          @Param("isEssence") boolean isEssence);

    CircleTopic selectByIdForUpdate(@Param("id") String id);

    int deleteById(@Param("id") String id);

    int clearRelatedDocId(@Param("docId") String docId);

    void adjustReplyCount(@Param("id") String id, @Param("delta") int delta);
}
