package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.SysLoginLog;

/**
 * 登录审计日志仓储端口。
 */
public interface LoginLogRepository {

    void insert(SysLoginLog log);

    PageResult<SysLoginLog> pageByUserId(Long userId, PageQuery pageQuery);
}
