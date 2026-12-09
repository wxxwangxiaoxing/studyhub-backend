package com.studyhub.app.controller;

import com.studyhub.app.dto.notification.NotificationQueryRequest;
import com.studyhub.app.dto.notification.NotificationVO;
import com.studyhub.app.dto.notification.UnreadCountVO;
import com.studyhub.app.service.NotificationService;
import com.studyhub.app.service.NotificationSseHub;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/**
 * 站内通知中心接口。
 */
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final NotificationSseHub notificationSseHub;

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@AuthenticationPrincipal AuthenticatedUser principal,
                             HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        Long userId = principal.getUserId();
        long unreadCount = notificationService.getUnreadCount(userId).getTotal();
        return notificationSseHub.connect(userId, unreadCount);
    }

    @GetMapping("/unread-count")
    public Result<UnreadCountVO> unreadCount(@AuthenticationPrincipal AuthenticatedUser principal) {
        return Result.ok(notificationService.getUnreadCount(principal.getUserId()));
    }

    @GetMapping
    public Result<PageResult<NotificationVO>> list(@AuthenticationPrincipal AuthenticatedUser principal,
                                                   NotificationQueryRequest query) {
        return Result.ok(notificationService.listNotifications(principal.getUserId(), query));
    }

    @PatchMapping("/{id}/read")
    public Result<Void> markRead(@AuthenticationPrincipal AuthenticatedUser principal,
                                 @PathVariable String id) {
        notificationService.markRead(principal.getUserId(), id);
        return Result.ok();
    }

    @PatchMapping("/read-all")
    public Result<Map<String, Integer>> markAllRead(@AuthenticationPrincipal AuthenticatedUser principal,
                                                    @RequestParam(required = false, defaultValue = "ALL") String category) {
        int updated = notificationService.markAllRead(principal.getUserId(), category);
        return Result.ok(Map.of("updatedCount", updated));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@AuthenticationPrincipal AuthenticatedUser principal,
                               @PathVariable String id) {
        notificationService.deleteNotification(principal.getUserId(), id);
        return Result.ok();
    }
}
