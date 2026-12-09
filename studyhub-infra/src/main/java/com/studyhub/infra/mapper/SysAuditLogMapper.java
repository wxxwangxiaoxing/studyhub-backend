package com.studyhub.infra.mapper;

import com.studyhub.domain.model.SysAuditLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface SysAuditLogMapper {

    void insert(SysAuditLog auditLog);

    long countLogs(@Param("actionType") String actionType, @Param("operatorId") Long operatorId,
                   @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    List<SysAuditLog> selectLogs(@Param("actionType") String actionType,
                                 @Param("operatorId") Long operatorId,
                                 @Param("from") LocalDateTime from,
                                 @Param("to") LocalDateTime to,
                                 @Param("offset") int offset,
                                 @Param("limit") int limit);
}
