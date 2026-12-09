package com.studyhub.domain.event;

/** 已提交的业务活动影响荣誉进度。附件活动通过文档 ID 定位作者。 */
public record HonorActivityChangedEvent(Long userId, String documentId, boolean topicPinnedByAnotherUser) {

    public static HonorActivityChangedEvent forUser(Long userId) {
        return new HonorActivityChangedEvent(userId, null, false);
    }

    public static HonorActivityChangedEvent forDocument(String documentId) {
        return new HonorActivityChangedEvent(null, documentId, false);
    }

    public static HonorActivityChangedEvent forTopicPin(Long authorId) {
        return new HonorActivityChangedEvent(authorId, null, true);
    }
}
