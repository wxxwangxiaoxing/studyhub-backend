package com.studyhub.infra.mapper;

import com.studyhub.domain.model.SysDictData;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SysDictMapper {

    List<SysDictData> selectActiveByType(@Param("dictType") String dictType);

    List<SysDictData> selectAllByType(@Param("dictType") String dictType);

    SysDictData selectById(@Param("id") Long id);

    Integer selectMaxDictValue(@Param("dictType") String dictType);

    boolean existsType(@Param("dictType") String dictType);

    boolean existsLabelInType(@Param("dictType") String dictType,
                              @Param("dictLabel") String dictLabel,
                              @Param("excludeId") Long excludeId);

    void insert(SysDictData data);

    void update(SysDictData data);
}
