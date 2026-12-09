package com.studyhub.app.controller;

import com.studyhub.app.dto.dict.DictItemVO;
import com.studyhub.app.dto.dict.SaveDictItemRequest;
import com.studyhub.app.service.DictService;
import com.studyhub.common.api.Result;
import com.studyhub.app.util.HttpServletRequestUtils;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端字典数据配置接口（管理员专用）。
 */
@RestController
@RequestMapping("/api/v1/admin/dicts")
@PreAuthorize(RolePolicy.HAS_ADMIN)
@RequiredArgsConstructor
public class AdminDictController {

    private final DictService dictService;

    @GetMapping("/{dictType}")
    public Result<List<DictItemVO>> listAll(@PathVariable String dictType) {
        return Result.ok(dictService.listAllByType(dictType));
    }

    @PostMapping("/{dictType}")
    public Result<DictItemVO> createItem(@AuthenticationPrincipal AuthenticatedUser admin,
                                         @PathVariable String dictType,
                                         @Valid @RequestBody SaveDictItemRequest request,
                                         HttpServletRequest httpRequest) {
        return Result.ok(dictService.createItem(admin, dictType, request,
                HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @PutMapping("/items/{id}")
    public Result<DictItemVO> updateItem(@AuthenticationPrincipal AuthenticatedUser admin,
                                         @PathVariable Long id,
                                         @Valid @RequestBody SaveDictItemRequest request,
                                         HttpServletRequest httpRequest) {
        return Result.ok(dictService.updateItem(admin, id, request,
                HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }
}
