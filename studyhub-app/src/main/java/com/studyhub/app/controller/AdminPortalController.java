package com.studyhub.app.controller;

import com.studyhub.app.dto.admin.AdminHotNewsQuery;
import com.studyhub.app.dto.admin.AdminOfficialToolVO;
import com.studyhub.app.dto.admin.AdminPortalToolQuery;
import com.studyhub.app.dto.admin.SaveOfficialToolRequest;
import com.studyhub.app.dto.admin.UpdateHotNewsSourceRequest;
import com.studyhub.app.dto.admin.UpdateOfficialToolRequest;
import com.studyhub.app.dto.portal.HotNewsItemVO;
import com.studyhub.app.dto.portal.HotNewsSourceVO;
import com.studyhub.app.dto.portal.ModerateHotNewsRequest;
import com.studyhub.app.service.PortalService;
import com.studyhub.app.util.HttpServletRequestUtils;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/portal")
@PreAuthorize(RolePolicy.HAS_ADMIN)
@RequiredArgsConstructor
public class AdminPortalController {

    private final PortalService portalService;

    @GetMapping("/tools")
    public Result<PageResult<AdminOfficialToolVO>> listTools(AdminPortalToolQuery query) {
        return Result.ok(portalService.listOfficialTools(query));
    }

    @PostMapping("/tools")
    public Result<AdminOfficialToolVO> createTool(@AuthenticationPrincipal AuthenticatedUser admin,
                                                  @Valid @RequestBody SaveOfficialToolRequest request,
                                                  HttpServletRequest httpRequest) {
        return Result.ok(portalService.createOfficialTool(admin, request, HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @PatchMapping("/tools/{id}")
    public Result<AdminOfficialToolVO> updateTool(@AuthenticationPrincipal AuthenticatedUser admin,
                                                  @PathVariable String id,
                                                  @Valid @RequestBody UpdateOfficialToolRequest request,
                                                  HttpServletRequest httpRequest) {
        return Result.ok(portalService.updateOfficialTool(admin, id, request, HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @GetMapping("/hot-news")
    public Result<PageResult<HotNewsItemVO>> listHotNews(AdminHotNewsQuery query) {
        return Result.ok(portalService.listManagedHotNews(query));
    }

    @GetMapping("/hot-news/sources")
    public Result<List<HotNewsSourceVO>> listSources() {
        return Result.ok(portalService.listHotNewsSources());
    }

    @PatchMapping("/hot-news/sources/{key}")
    public Result<HotNewsSourceVO> updateSource(@AuthenticationPrincipal AuthenticatedUser admin,
                                                @PathVariable String key,
                                                @Valid @RequestBody UpdateHotNewsSourceRequest request,
                                                HttpServletRequest httpRequest) {
        return Result.ok(portalService.updateHotNewsSource(admin, key, request,
                HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }

    @PatchMapping("/hot-news/{newsId}/moderation")
    public Result<HotNewsItemVO> moderateHotNews(@AuthenticationPrincipal AuthenticatedUser admin,
                                                 @PathVariable String newsId,
                                                 @Valid @RequestBody ModerateHotNewsRequest request,
                                                 HttpServletRequest httpRequest) {
        return Result.ok(portalService.moderateHotNews(admin, newsId, request,
                HttpServletRequestUtils.resolveClientIp(httpRequest)));
    }
}
