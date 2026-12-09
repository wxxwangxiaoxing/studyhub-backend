package com.studyhub.domain.port;

import com.studyhub.domain.model.SysDictData;

import java.util.List;

/**
 * 字典数据访问端口。
 */
public interface DictRepository {

    List<SysDictData> selectActiveByType(String dictType);

    List<SysDictData> selectAllByType(String dictType);

    SysDictData selectById(Long id);

    Integer selectMaxDictValue(String dictType);

    boolean existsType(String dictType);

    boolean existsLabelInType(String dictType, String dictLabel, Long excludeId);

    void insert(SysDictData data);

    void update(SysDictData data);
}
