package com.studyhub.infra.mapper;

import com.studyhub.domain.model.UserNotification;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface UserNotificationMapper {

    int insertIgnore(UserNotification notification);

    long countByRecipient(@Param("recipientId") Long recipientId,
                          @Param("category") Integer category,
                          @Param("unreadOnly") boolean unreadOnly);

    List<UserNotification> selectPageByRecipient(@Param("recipientId") Long recipientId,
                                                 @Param("category") Integer category,
                                                 @Param("unreadOnly") boolean unreadOnly,
                                                 @Param("offset") int offset,
                                                 @Param("limit") int limit);

    long countUnreadTotal(@Param("recipientId") Long recipientId);

    List<Map<String, Object>> countUnreadGroupByCategory(@Param("recipientId") Long recipientId);

    int markRead(@Param("id") String id, @Param("recipientId") Long recipientId);

    int markAllRead(@Param("recipientId") Long recipientId, @Param("category") Integer category);

    int deleteById(@Param("id") String id, @Param("recipientId") Long recipientId);
}
