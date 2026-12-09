package com.studyhub.infra.repository;

import com.studyhub.domain.model.SysDictData;
import com.studyhub.domain.port.DictRepository;
import com.studyhub.infra.mapper.SysDictMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 字典仓储 MyBatis 适配器。
 */
@Repository
@RequiredArgsConstructor
public class DictRepositoryImpl implements DictRepository {

    private final SysDictMapper mapper;

    @Override
    public List<SysDictData> selectActiveByType(String dictType) {
        return mapper.selectActiveByType(dictType);
    }

    @Override
    public List<SysDictData> selectAllByType(String dictType) {
        return mapper.selectAllByType(dictType);
    }

    @Override
    public SysDictData selectById(Long id) {
        return mapper.selectById(id);
    }

    @Override
    public Integer selectMaxDictValue(String dictType) {
        return mapper.selectMaxDictValue(dictType);
    }

    @Override
    public boolean existsType(String dictType) {
        return mapper.existsType(dictType);
    }

    @Override
    public boolean existsLabelInType(String dictType, String dictLabel, Long excludeId) {
        return mapper.existsLabelInType(dictType, dictLabel, excludeId);
    }

    @Override
    public void insert(SysDictData data) {
        mapper.insert(data);
    }

    @Override
    public void update(SysDictData data) {
        mapper.update(data);
    }
}
