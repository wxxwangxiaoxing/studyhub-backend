package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.SysAuditLog;
import com.studyhub.domain.port.AuditLogRepository;
import com.studyhub.infra.mapper.SysAuditLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class AuditLogRepositoryImpl implements AuditLogRepository {

    private final SysAuditLogMapper sysAuditLogMapper;

    @Override
    public void insert(SysAuditLog auditLog) {
        sysAuditLogMapper.insert(auditLog);
    }

    @Override
    public PageResult<SysAuditLog> pageLogs(String actionType, Long operatorId,
                                             java.time.LocalDateTime from, java.time.LocalDateTime to,
                                             PageQuery pageQuery) {
        int page = pageQuery.clampPage();
        int size = pageQuery.clampSize();
        long total = sysAuditLogMapper.countLogs(actionType, operatorId, from, to);
        if (total == 0) {
            return PageResult.of(Collections.emptyList(), 0L, page, size);
        }
        List<SysAuditLog> items = sysAuditLogMapper.selectLogs(
                actionType, operatorId, from, to, pageQuery.getOffset(), size);
        return PageResult.of(items, total, page, size);
    }
}
