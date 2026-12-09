package com.studyhub.app.controller;

import com.studyhub.app.dto.growth.CheckinVO;
import com.studyhub.app.dto.growth.GrantBadgeRequest;
import com.studyhub.app.dto.growth.HonorBadgeVO;
import com.studyhub.app.dto.growth.PinBadgesRequest;
import com.studyhub.app.dto.growth.PinnedBadgeVO;
import com.studyhub.app.dto.growth.ReadLaterRequest;
import com.studyhub.app.dto.growth.ReadLaterVO;
import com.studyhub.app.util.HttpServletRequestUtils;
import com.studyhub.app.service.UserGrowthService;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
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

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 个人成长域接口（签到、稍后阅读、荣誉墙、用户关注与管理员授章）。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class UserGrowthController {

    private final UserGrowthService userGrowthService;

    @PostMapping("/users/me/checkin")
    public Result<CheckinVO> checkin(@AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(userGrowthService.checkin(principal.getUserId()));
    }

    @GetMapping("/users/me/read-later")
    public Result<List<ReadLaterVO>> listReadLater(@AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(userGrowthService.listReadLater(principal.getUserId()));
    }

    @PostMapping("/users/me/read-later")
    public Result<ReadLaterVO> addReadLater(@AuthenticationPrincipal AuthenticatedUser principal,
                                            @Valid @RequestBody ReadLaterRequest request) {
        return Result.ok(userGrowthService.addReadLater(principal.getUserId(), request));
    }

    @DeleteMapping("/users/me/read-later/{refId}")
    public Result<Void> removeReadLater(@AuthenticationPrincipal AuthenticatedUser principal,
                                        @PathVariable String refId,
                                        @RequestParam String itemKind) {
        userGrowthService.removeReadLater(principal.getUserId(), itemKind, refId);
        return Result.ok();
    }

    @GetMapping("/users/me/badges")
    public Result<List<HonorBadgeVO>> listMyBadges(@AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(userGrowthService.listMyBadges(principal.getUserId()));
    }

    @PutMapping("/users/me/badges/pinned")
    public Result<List<HonorBadgeVO>> updatePinnedBadges(@AuthenticationPrincipal AuthenticatedUser principal,
                                                         @Valid @RequestBody PinBadgesRequest request) {
        return Result.ok(userGrowthService.updatePinnedBadges(principal.getUserId(), request));
    }

    @GetMapping("/users/badges/pinned/batch")
    public Result<Map<Long, List<PinnedBadgeVO>>> listPublicPinnedBadgesBatch(@RequestParam String ids) {
        List<Long> userIds;
        try {
            userIds = Arrays.stream(ids.split(","))
                    .map(String::trim)
                    .filter(id -> !id.isEmpty())
                    .map(Long::valueOf)
                    .filter(id -> id > 0)
                    .distinct()
                    .toList();
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "ids 必须为逗号分隔的用户 ID");
        }
        if (userIds.isEmpty() || userIds.size() > 50) {
            throw new BizException(ErrorCode.BAD_REQUEST, "ids 数量必须在 1 到 50 之间");
        }
        return Result.ok(userGrowthService.listPublicPinnedBadgesBatch(userIds));
    }

    @GetMapping("/users/{userId}/badges/pinned")
    public Result<List<PinnedBadgeVO>> listPublicPinnedBadges(@PathVariable Long userId) {
        return Result.ok(userGrowthService.listPublicPinnedBadges(userId));
    }

    @PutMapping("/users/{userId}/follow")
    public Result<Void> follow(@AuthenticationPrincipal AuthenticatedUser principal,
                               @PathVariable Long userId) {
        userGrowthService.followUser(principal.getUserId(), userId);
        return Result.ok();
    }

    @DeleteMapping("/users/{userId}/follow")
    public Result<Void> unfollow(@AuthenticationPrincipal AuthenticatedUser principal,
                                 @PathVariable Long userId) {
        userGrowthService.unfollowUser(principal.getUserId(), userId);
        return Result.ok();
    }

    @PostMapping("/admin/badges/grant")
    @PreAuthorize(RolePolicy.HAS_ADMIN)
    public Result<Void> grantBadge(@AuthenticationPrincipal AuthenticatedUser admin,
                                   @Valid @RequestBody GrantBadgeRequest request,
                                   HttpServletRequest httpRequest) {
        userGrowthService.grantBadge(admin, request, HttpServletRequestUtils.resolveClientIp(httpRequest));
        return Result.ok();
    }

}
