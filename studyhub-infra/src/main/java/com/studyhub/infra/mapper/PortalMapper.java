package com.studyhub.infra.mapper;

import com.studyhub.domain.model.HotNewsItem;
import com.studyhub.domain.model.HotNewsSource;
import com.studyhub.domain.model.PortalAiTool;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface PortalMapper {

    List<PortalAiTool> selectVisibleTools(@Param("userId") Long userId,
                                          @Param("category") Integer category,
                                          @Param("keyword") String keyword);

    PortalAiTool selectToolById(@Param("id") String id);

    void insertCustomTool(PortalAiTool tool);

    int deleteCustomTool(@Param("id") String id, @Param("ownerId") Long ownerId);

    List<String> selectPinnedToolIds(@Param("userId") Long userId);

    void insertPinnedToolIgnore(@Param("userId") Long userId, @Param("toolId") String toolId);

    void deletePinnedTool(@Param("userId") Long userId, @Param("toolId") String toolId);

    List<HotNewsItem> selectActiveHotNews(@Param("sourceKey") String sourceKey, @Param("limit") int limit);

    HotNewsItem selectHotNewsById(@Param("id") String id);

    int updateHotNewsModeration(@Param("id") String id,
                                @Param("isPinned") boolean isPinned,
                                @Param("isBlocked") boolean isBlocked);

    List<HotNewsSource> selectHotNewsSources();

    HotNewsSource selectHotNewsSourceByKey(@Param("sourceKey") String sourceKey);

    long countOfficialTools(@Param("keyword") String keyword);

    List<PortalAiTool> selectOfficialTools(@Param("keyword") String keyword,
                                           @Param("offset") int offset, @Param("limit") int limit);

    int updateOfficialTool(@Param("id") String id,
                           @Param("expectedName") String expectedName,
                           @Param("expectedUrl") String expectedUrl,
                           @Param("expectedCategory") Integer expectedCategory,
                           @Param("expectedTag") String expectedTag,
                           @Param("expectedEnabled") Boolean expectedEnabled,
                           @Param("expectedSortOrder") Integer expectedSortOrder,
                           @Param("name") String name,
                           @Param("url") String url,
                           @Param("category") Integer category,
                           @Param("tag") String tag,
                           @Param("enabled") Boolean enabled,
                           @Param("sortOrder") Integer sortOrder);

    long countHotNews(@Param("blocked") Boolean blocked);

    List<HotNewsItem> selectHotNews(@Param("blocked") Boolean blocked,
                                    @Param("offset") int offset, @Param("limit") int limit);

    int updateHotNewsModerationIfCurrent(@Param("id") String id,
                                         @Param("expectedPinned") boolean expectedPinned,
                                         @Param("expectedBlocked") boolean expectedBlocked,
                                         @Param("isPinned") boolean isPinned,
                                         @Param("isBlocked") boolean isBlocked);

    int updateHotNewsSourceIfCurrent(@Param("sourceKey") String sourceKey,
                                     @Param("expectedEnabled") boolean expectedEnabled,
                                     @Param("expectedIntervalMinutes") int expectedIntervalMinutes,
                                     @Param("enabled") boolean enabled,
                                     @Param("intervalMinutes") int intervalMinutes);

    List<HotNewsItem> selectHotNewsForAgent(@Param("limit") int limit);

    int blockHotNewsIfCurrent(@Param("id") String id, @Param("expectedBlocked") boolean expectedBlocked);

    int upsertHotNews(HotNewsItem item);

    int updateHotNewsSourceStatus(@Param("sourceKey") String sourceKey,
                                  @Param("syncedAt") LocalDateTime syncedAt,
                                  @Param("status") Integer status,
                                  @Param("lastError") String lastError);
}
