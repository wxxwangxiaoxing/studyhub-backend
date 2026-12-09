package com.studyhub.infra.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface DocReactionMapper {

    int countReaction(@Param("docId") String docId,
                      @Param("userId") Long userId,
                      @Param("reactionType") int reactionType);

    List<String> selectReactedDocIds(@Param("userId") Long userId,
                                     @Param("docIds") List<String> docIds,
                                     @Param("reactionType") int reactionType);

    int insertIgnore(@Param("docId") String docId,
                     @Param("userId") Long userId,
                     @Param("reactionType") int reactionType);

    int deleteReaction(@Param("docId") String docId,
                       @Param("userId") Long userId,
                       @Param("reactionType") int reactionType);

    int deleteByDocId(@Param("docId") String docId);
}
