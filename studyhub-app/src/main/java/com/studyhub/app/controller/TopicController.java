package com.studyhub.app.controller;

import com.studyhub.app.dto.circle.CreateTopicRequest;
import com.studyhub.app.dto.circle.ModerateTopicRequest;
import com.studyhub.app.dto.circle.TopicQueryRequest;
import com.studyhub.app.dto.circle.TopicVO;
import com.studyhub.app.service.TopicService;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 圈子话题与治理接口。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TopicController {

    private final TopicService topicService;

    @GetMapping("/topics")
    public Result<PageResult<TopicVO>> listTopics(TopicQueryRequest query) {
        return Result.ok(topicService.listTopics(query));
    }

    @GetMapping("/topics/{topicId}")
    public Result<TopicVO> getTopicDetail(@PathVariable String topicId) {
        return Result.ok(topicService.getTopicDetail(topicId));
    }

    @PostMapping("/circles/{circleId}/topics")
    public Result<TopicVO> createTopic(@AuthenticationPrincipal AuthenticatedUser principal,
                                       @PathVariable String circleId,
                                       @Valid @RequestBody CreateTopicRequest request) {
        return Result.ok(topicService.createTopic(principal, circleId, request));
    }

    @PatchMapping("/topics/{topicId}/moderation")
    public Result<TopicVO> moderateTopic(@AuthenticationPrincipal AuthenticatedUser principal,
                                         @PathVariable String topicId,
                                         @RequestBody ModerateTopicRequest request) {
        return Result.ok(topicService.moderateTopic(principal, topicId, request));
    }

    @DeleteMapping("/topics/{topicId}")
    public Result<Void> deleteTopic(@AuthenticationPrincipal AuthenticatedUser principal,
                                    @PathVariable String topicId) {
        topicService.deleteTopic(principal, topicId);
        return Result.ok();
    }
}
