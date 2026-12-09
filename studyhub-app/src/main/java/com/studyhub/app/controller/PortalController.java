package com.studyhub.app.controller;

import com.studyhub.app.dto.portal.CreateCustomToolRequest;
import com.studyhub.app.dto.portal.HotNewsItemVO;
import com.studyhub.app.dto.portal.PortalToolVO;
import com.studyhub.app.dto.portal.PortalToolsResponse;
import com.studyhub.app.service.PortalService;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 首页 AI 工具导航与编程实时热榜接口。
 */
@RestController
@RequestMapping("/api/v1/portal")
@RequiredArgsConstructor
public class PortalController {

    private final PortalService portalService;

    @GetMapping("/tools")
    public Result<PortalToolsResponse> listTools(@RequestParam(required = false, defaultValue = "ALL") String category,
                                                 @RequestParam(required = false) String keyword,
                                                 @AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(portalService.listTools(category, keyword, principal));
    }

    @PutMapping("/tools/{toolId}/pin")
    public Result<Void> pinTool(@AuthenticationPrincipal AuthenticatedUser principal,
                                @PathVariable String toolId) {
        portalService.pinTool(principal.getUserId(), toolId);
        return Result.ok();
    }

    @DeleteMapping("/tools/{toolId}/pin")
    public Result<Void> unpinTool(@AuthenticationPrincipal AuthenticatedUser principal,
                                  @PathVariable String toolId) {
        portalService.unpinTool(principal.getUserId(), toolId);
        return Result.ok();
    }

    @PostMapping("/tools/custom")
    public Result<PortalToolVO> createCustomTool(@AuthenticationPrincipal AuthenticatedUser principal,
                                                 @Valid @RequestBody CreateCustomToolRequest request) {
        return Result.ok(portalService.createCustomTool(principal.getUserId(), request));
    }

    @DeleteMapping("/tools/custom/{toolId}")
    public Result<Void> deleteCustomTool(@AuthenticationPrincipal AuthenticatedUser principal,
                                         @PathVariable String toolId) {
        portalService.deleteCustomTool(principal.getUserId(), toolId);
        return Result.ok();
    }

    @GetMapping("/hot-news")
    public Result<List<HotNewsItemVO>> listHotNews(@RequestParam(required = false, defaultValue = "ALL") String sourceKey,
                                                   @AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(portalService.listHotNews(sourceKey, principal));
    }
}
