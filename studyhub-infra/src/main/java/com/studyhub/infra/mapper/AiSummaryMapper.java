package com.studyhub.infra.mapper;

import com.studyhub.domain.model.AiSummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AiSummaryMapper {

    int insertIgnore(AiSummary summary);

    int updateStaleResult(AiSummary summary);

    AiSummary selectByTargetAndVersion(@Param("targetType") String targetType,
                                       @Param("targetId") String targetId,
                                       @Param("sourceVersion") String sourceVersion);

    AiSummary selectByTaskId(@Param("taskId") String taskId);

    AiSummary selectLatestSucceeded(@Param("targetType") String targetType,
                                    @Param("targetId") String targetId);
}
