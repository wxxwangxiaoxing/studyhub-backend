package com.studyhub.app.controller;

import com.studyhub.app.dto.dict.DictItemVO;
import com.studyhub.app.service.DictService;
import com.studyhub.common.api.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 公共字典查询接口（供前端下拉与筛选动态加载）。
 */
@RestController
@RequestMapping("/api/v1/dicts")
@RequiredArgsConstructor
public class DictController {

    private final DictService dictService;

    @GetMapping("/{dictType}")
    public Result<List<DictItemVO>> listActive(@PathVariable String dictType) {
        return Result.ok(dictService.listActiveByType(dictType));
    }
}
