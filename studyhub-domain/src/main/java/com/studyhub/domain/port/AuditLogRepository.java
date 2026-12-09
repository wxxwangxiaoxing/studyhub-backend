package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.SysAuditLog;

import java.time.LocalDateTime;

public interface AuditLogRepository {

    void insert(SysAuditLog auditLog);

    PageResult<SysAuditLog> pageLogs(String actionType, Long operatorId,
                                     LocalDateTime from, LocalDateTime to, PageQuery pageQuery);
}
