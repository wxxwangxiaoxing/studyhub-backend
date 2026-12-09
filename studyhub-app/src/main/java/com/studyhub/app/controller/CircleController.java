package com.studyhub.app.controller;

import com.studyhub.app.dto.circle.CircleJoinRequestVO;
import com.studyhub.app.dto.circle.CircleQueryRequest;
import com.studyhub.app.dto.circle.CircleVO;
import com.studyhub.app.dto.circle.CreateCircleRequest;
import com.studyhub.app.dto.circle.JoinRequestBody;
import com.studyhub.app.dto.circle.ReviewJoinRequest;
import com.studyhub.app.dto.circle.UpdateCirclePolicyRequest;
import com.studyhub.app.service.CircleService;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 学习圈子与入圈审批接口。
 */
@RestController
@RequestMapping("/api/v1/circles")
@RequiredArgsConstructor
@Tag(name = "学习圈子", description = "圈子浏览、成员管理与入圈审批")
@SecurityScheme(name = CircleController.BEARER_AUTH, type = SecuritySchemeType.HTTP, scheme = "bearer",
        bearerFormat = "JWT", description = "登录后获取的 Access Token")
public class CircleController {

    static final String BEARER_AUTH = "bearerAuth";

    private final CircleService circleService;

    /** 读取圈子分页，并将可选的登录身份传给服务。 */
    @GetMapping
    @Operation(summary = "分页查询圈子", description = "游客可浏览启用的圈子。仅查询已加入的圈子时需要登录。")
    public Result<PageResult<CircleVO>> list(@ParameterObject CircleQueryRequest query,
                                             @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(circleService.listCircles(query, principal));
    }

    /** 校验创建参数并交给服务创建圈子。 */
    @PostMapping
    @Operation(summary = "创建圈子", description = "创建者自动成为圈主。",
            security = @SecurityRequirement(name = BEARER_AUTH))
    public Result<CircleVO> create(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
                                   @Valid @RequestBody CreateCircleRequest request) {
        return Result.ok(circleService.createCircle(principal, request));
    }

    /** 查询单个圈子，并为登录用户补充入圈状态。 */
    @GetMapping("/{circleId}")
    @Operation(summary = "查询圈子详情", description = "游客可查看。登录后同时返回成员状态和待审批状态。")
    public Result<CircleVO> detail(@PathVariable String circleId,
                                   @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(circleService.getCircleDetail(circleId, principal));
    }

    /** 使用当前登录用户的身份直接加入圈子。 */
    @PostMapping("/{circleId}/join")
    @Operation(summary = "直接加入圈子", description = "仅适用于启用的公开圈子。审批制圈子需要提交入圈申请。",
            security = @SecurityRequirement(name = BEARER_AUTH))
    public Result<Void> join(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
                             @PathVariable String circleId) {
        circleService.joinCircle(principal.getUserId(), circleId);
        return Result.ok();
    }

    /** 使用当前登录用户的身份退出圈子。 */
    @DeleteMapping("/{circleId}/leave")
    @Operation(summary = "退出圈子", description = "移除当前用户的成员关系。圈主不能退出自己的圈子。",
            security = @SecurityRequirement(name = BEARER_AUTH))
    public Result<Void> leave(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
                              @PathVariable String circleId) {
        circleService.leaveCircle(principal.getUserId(), circleId);
        return Result.ok();
    }

    /** 校验可选的申请说明并提交入圈申请。 */
    @PostMapping("/{circleId}/join-requests")
    @Operation(summary = "提交入圈申请", description = "适用于启用的审批制圈子。请求体可省略，提交成功后通知圈主。",
            security = @SecurityRequirement(name = BEARER_AUTH))
    public Result<CircleJoinRequestVO> submitJoinRequest(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
                                                         @PathVariable String circleId,
                                                         @Valid @RequestBody(required = false) JoinRequestBody body) {
        return Result.ok(circleService.submitJoinRequest(principal.getUserId(), circleId, body));
    }

    /** 撤回当前登录用户的待审批申请。 */
    @DeleteMapping("/{circleId}/join-requests/me")
    @Operation(summary = "撤回入圈申请", description = "仅撤回当前用户在指定圈子内的待审批申请。",
            security = @SecurityRequirement(name = BEARER_AUTH))
    public Result<Void> cancelJoinRequest(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
                                          @PathVariable String circleId) {
        circleService.cancelJoinRequest(principal.getUserId(), circleId);
        return Result.ok();
    }

    /** 将申请状态筛选条件传给圈子服务。 */
    @GetMapping("/{circleId}/join-requests")
    @Operation(summary = "查询入圈申请", description = "仅该圈圈主或平台管理员可查看，默认查询待审批申请。",
            security = @SecurityRequirement(name = BEARER_AUTH))
    public Result<List<CircleJoinRequestVO>> listJoinRequests(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
                                                              @PathVariable String circleId,
                                                              @Parameter(description = "PENDING、APPROVED、REJECTED，或用 ALL 查询全部状态",
                                                                      schema = @Schema(defaultValue = "PENDING"))
                                                              @RequestParam(required = false, defaultValue = "PENDING") String status) {
        return Result.ok(circleService.listJoinRequests(principal, circleId, status));
    }

    /** 校验审批结果并处理指定的入圈申请。 */
    @PostMapping("/{circleId}/join-requests/{reqId}/review")
    @Operation(summary = "审批入圈申请", description = "仅该圈圈主或平台管理员可审批待处理申请。通过时登记成员，并通知申请人。",
            security = @SecurityRequirement(name = BEARER_AUTH))
    public Result<CircleJoinRequestVO> reviewJoinRequest(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
                                          @PathVariable String circleId,
                                          @PathVariable String reqId,
                                          @Valid @RequestBody ReviewJoinRequest request) {
        return Result.ok(circleService.reviewJoinRequest(principal, circleId, reqId, request));
    }

    /** 校验新策略并返回更新后的圈子详情。 */
    @PatchMapping("/{circleId}/policy")
    @Operation(summary = "更新入圈策略", description = "仅该圈圈主或平台管理员可在 PUBLIC 和 APPROVAL 之间切换。已有申请保留原状态。",
            security = @SecurityRequirement(name = BEARER_AUTH))
    public Result<CircleVO> updatePolicy(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal,
                                         @PathVariable String circleId,
                                         @Valid @RequestBody UpdateCirclePolicyRequest request) {
        return Result.ok(circleService.updatePolicy(principal, circleId, request));
    }
}
