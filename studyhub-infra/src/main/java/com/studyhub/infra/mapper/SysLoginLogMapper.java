package com.studyhub.infra.mapper;

import com.studyhub.domain.model.SysLoginLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SysLoginLogMapper {

    int insert(SysLoginLog log);

    long countByUserId(@Param("userId") Long userId);

    List<SysLoginLog> selectPageByUserId(@Param("userId") Long userId,
                                         @Param("offset") int offset,
                                         @Param("limit") int limit);
}
