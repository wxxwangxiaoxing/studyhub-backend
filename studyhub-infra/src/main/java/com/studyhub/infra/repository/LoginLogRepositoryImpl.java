package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.SysLoginLog;
import com.studyhub.domain.port.LoginLogRepository;
import com.studyhub.infra.mapper.SysLoginLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class LoginLogRepositoryImpl implements LoginLogRepository {

    private final SysLoginLogMapper sysLoginLogMapper;

    @Override
    public void insert(SysLoginLog log) {
        sysLoginLogMapper.insert(log);
    }

    @Override
    public PageResult<SysLoginLog> pageByUserId(Long userId, PageQuery pageQuery) {
        int page = pageQuery.clampPage();
        int size = pageQuery.clampSize();
        long total = sysLoginLogMapper.countByUserId(userId);
        if (total == 0) {
            return PageResult.of(Collections.emptyList(), 0L, page, size);
        }
        List<SysLoginLog> items = sysLoginLogMapper.selectPageByUserId(userId, pageQuery.getOffset(), size);
        return PageResult.of(items, total, page, size);
    }
}
