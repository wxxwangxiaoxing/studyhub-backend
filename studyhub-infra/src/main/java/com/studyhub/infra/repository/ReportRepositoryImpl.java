package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.ContentReport;
import com.studyhub.domain.port.ReportRepository;
import com.studyhub.infra.mapper.ContentReportMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ReportRepositoryImpl implements ReportRepository {

    private final ContentReportMapper contentReportMapper;

    @Override
    public void insert(ContentReport report) {
        contentReportMapper.insert(report);
    }

    @Override
    public Optional<ContentReport> findById(String id) {
        return Optional.ofNullable(contentReportMapper.selectById(id));
    }

    @Override
    public PageResult<ContentReport> pageReports(Integer status, Integer targetType, PageQuery pageQuery) {
        int page = pageQuery.clampPage();
        int size = pageQuery.clampSize();
        long total = contentReportMapper.countReports(status, targetType);
        if (total == 0) {
            return PageResult.of(Collections.emptyList(), 0L, page, size);
        }
        List<ContentReport> items = contentReportMapper.selectReports(status, targetType, pageQuery.getOffset(), size);
        return PageResult.of(items, total, page, size);
    }

    @Override
    public int resolve(String id, int status, Long resolverId, String resolutionNote, LocalDateTime resolvedAt) {
        return contentReportMapper.resolve(id, status, resolverId, resolutionNote, resolvedAt);
    }
}
