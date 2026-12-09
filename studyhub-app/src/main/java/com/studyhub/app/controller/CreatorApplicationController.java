package com.studyhub.app.controller;

import com.studyhub.app.dto.growth.ApplyCreatorRequest;
import com.studyhub.app.dto.growth.CreatorApplicationVO;
import com.studyhub.app.dto.growth.CreatorStatusVO;
import com.studyhub.app.service.CreatorApplicationService;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证创作者自助申请与成长达标自动升级接口。
 */
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class CreatorApplicationController {

    private final CreatorApplicationService creatorApplicationService;

    @GetMapping("/creator-status")
    public Result<CreatorStatusVO> getCreatorStatus(@org.springframework.security.core.annotation.AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(creatorApplicationService.getMyCreatorStatus(principal));
    }

    @PostMapping("/creator-applications")
    public Result<CreatorApplicationVO> applyForCreator(@org.springframework.security.core.annotation.AuthenticationPrincipal AuthenticatedUser principal,
                                                        @Valid @RequestBody ApplyCreatorRequest request) {
        return Result.ok(creatorApplicationService.applyForCreator(principal, request));
    }

    @PostMapping("/creator-upgrade")
    public Result<CreatorStatusVO> autoUpgrade(@org.springframework.security.core.annotation.AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(creatorApplicationService.autoUpgradeIfEligible(principal));
    }
}
