package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.ContentReport;

import java.time.LocalDateTime;
import java.util.Optional;

public interface ReportRepository {

    void insert(ContentReport report);

    Optional<ContentReport> findById(String id);

    PageResult<ContentReport> pageReports(Integer status, Integer targetType, PageQuery pageQuery);

    int resolve(String id, int status, Long resolverId, String resolutionNote, LocalDateTime resolvedAt);
}
