package com.studyhub.app.service;

import com.studyhub.app.dto.circle.CreateTopicRequest;
import com.studyhub.app.dto.circle.ModerateTopicRequest;
import com.studyhub.app.dto.circle.TopicQueryRequest;
import com.studyhub.app.dto.circle.TopicVO;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.domain.model.CircleTopic;

import java.util.Optional;

/**
 * 圈子话题与治理服务接口。
 */
public interface TopicService {

    PageResult<TopicVO> listTopics(TopicQueryRequest query);

    TopicVO getTopicDetail(String topicId);

    TopicVO createTopic(AuthenticatedUser principal, String circleId, CreateTopicRequest request);

    TopicVO moderateTopic(AuthenticatedUser principal, String topicId, ModerateTopicRequest request);

    Optional<CircleTopic> removeReportedTopic(String topicId);

    void deleteTopic(AuthenticatedUser principal, String topicId);
}
