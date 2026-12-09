package com.studyhub.infra.mapper;

import com.studyhub.domain.model.ContentReport;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ContentReportMapper {

    void insert(ContentReport report);

    ContentReport selectById(@Param("id") String id);

    long countReports(@Param("status") Integer status, @Param("targetType") Integer targetType);

    List<ContentReport> selectReports(@Param("status") Integer status,
                                      @Param("targetType") Integer targetType,
                                      @Param("offset") int offset,
                                      @Param("limit") int limit);

    int resolve(@Param("id") String id,
                @Param("status") int status,
                @Param("resolverId") Long resolverId,
                @Param("resolutionNote") String resolutionNote,
                @Param("resolvedAt") LocalDateTime resolvedAt);
}
