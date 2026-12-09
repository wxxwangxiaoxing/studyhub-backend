package com.studyhub.app.service;

import com.studyhub.app.dto.dict.DictItemVO;
import com.studyhub.app.dto.dict.SaveDictItemRequest;

import java.util.List;

import com.studyhub.common.auth.AuthenticatedUser;

public interface DictService {

    List<DictItemVO> listActiveByType(String dictType);

    List<String> listActiveLabelsByType(String dictType);

    List<DictItemVO> listAllByType(String dictType);

    DictItemVO createItem(AuthenticatedUser admin, String dictType, SaveDictItemRequest request, String clientIp);

    DictItemVO updateItem(AuthenticatedUser admin, Long id, SaveDictItemRequest request, String clientIp);
}
