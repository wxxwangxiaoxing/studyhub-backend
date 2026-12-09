package com.studyhub.app.service.impl;

import com.studyhub.app.dto.dict.DictItemVO;
import com.studyhub.app.dto.dict.SaveDictItemRequest;
import com.studyhub.app.service.DictService;
import com.studyhub.app.service.AuditLogRecorder;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.constant.AdminConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.model.SysDictData;
import com.studyhub.domain.port.DictRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class DictServiceImpl implements DictService {

    private final DictRepository sysDictMapper;
    private final AuditLogRecorder auditLogRecorder;

    @Override
    public List<DictItemVO> listActiveByType(String dictType) {
        return sysDictMapper.selectActiveByType(dictType).stream()
                .map(this::toVO)
                .toList();
    }

    @Override
    public List<String> listActiveLabelsByType(String dictType) {
        return listActiveByType(dictType).stream()
                .map(DictItemVO::getDictLabel)
                .toList();
    }

    @Override
    public List<DictItemVO> listAllByType(String dictType) {
        return sysDictMapper.selectAllByType(dictType).stream()
                .map(this::toVO)
                .toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DictItemVO createItem(AuthenticatedUser admin, String dictType, SaveDictItemRequest request, String clientIp) {
        if (!sysDictMapper.existsType(dictType)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "字典类型不存在: " + dictType);
        }
        String label = request.getDictLabel().trim();
        if (sysDictMapper.existsLabelInType(dictType, label, null)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "字典标签已存在: " + label);
        }
        Integer maxVal = sysDictMapper.selectMaxDictValue(dictType);
        int nextValue = maxVal == null ? 0 : maxVal + 1;

        SysDictData entity = SysDictData.builder()
                .dictType(dictType)
                .dictSort(request.getDictSort() != null ? request.getDictSort() : 0)
                .dictLabel(label)
                .dictValue(nextValue)
                .cssClass(request.getCssClass() != null ? request.getCssClass().trim() : "")
                .isDefault(Boolean.TRUE.equals(request.getIsDefault()))
                .status(request.getStatus() != null ? request.getStatus() : 0)
                .remark(request.getRemark() != null ? request.getRemark().trim() : "")
                .build();
        sysDictMapper.insert(entity);
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_DICT_SAVE, "DICT:" + dictType + ":" + entity.getId(),
                null, Map.of("label", entity.getDictLabel(), "value", entity.getDictValue(), "status", entity.getStatus()),
                null, clientIp);
        return toVO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DictItemVO updateItem(AuthenticatedUser admin, Long id, SaveDictItemRequest request, String clientIp) {
        SysDictData existing = sysDictMapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "字典项不存在");
        }
        Map<String, Object> before = Map.of("label", existing.getDictLabel(), "sort", existing.getDictSort(),
                "status", existing.getStatus(), "default", existing.getIsDefault());
        String label = request.getDictLabel().trim();
        if (sysDictMapper.existsLabelInType(existing.getDictType(), label, id)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "字典标签已存在: " + label);
        }
        existing.setDictLabel(label);
        existing.setDictSort(request.getDictSort() != null ? request.getDictSort() : existing.getDictSort());
        existing.setCssClass(request.getCssClass() != null ? request.getCssClass().trim() : "");
        existing.setIsDefault(Boolean.TRUE.equals(request.getIsDefault()));
        existing.setStatus(request.getStatus() != null ? request.getStatus() : existing.getStatus());
        existing.setRemark(request.getRemark() != null ? request.getRemark().trim() : "");
        sysDictMapper.update(existing);
        auditLogRecorder.record(admin.getUserId(), AdminConstants.ACTION_DICT_SAVE, "DICT:" + existing.getDictType() + ":" + id,
                before, Map.of("label", existing.getDictLabel(), "sort", existing.getDictSort(),
                        "status", existing.getStatus(), "default", existing.getIsDefault()), null, clientIp);
        return toVO(existing);
    }

    private DictItemVO toVO(SysDictData data) {
        return DictItemVO.builder()
                .id(data.getId())
                .dictType(data.getDictType())
                .dictSort(data.getDictSort())
                .dictLabel(data.getDictLabel())
                .dictValue(data.getDictValue())
                .cssClass(data.getCssClass())
                .isDefault(data.getIsDefault())
                .status(data.getStatus())
                .remark(data.getRemark())
                .build();
    }
}
