package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.HotNewsItem;
import com.studyhub.domain.model.HotNewsSource;
import com.studyhub.domain.model.PortalAiTool;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 首页 AI 工具导航与编程热榜仓储接口。
 */
public interface PortalRepository {

    List<PortalAiTool> listVisibleTools(Long userId, Integer category, String keyword);

    Optional<PortalAiTool> findToolById(String toolId);

    void insertCustomTool(PortalAiTool tool);

    void deleteCustomTool(String toolId, Long ownerId);

    List<String> listPinnedToolIds(Long userId);

    void pinToolIgnore(Long userId, String toolId);

    void unpinTool(Long userId, String toolId);

    List<HotNewsItem> listActiveHotNews(String sourceKey, int limit);

    Optional<HotNewsItem> findHotNewsById(String newsId);

    void updateHotNewsModeration(String newsId, boolean isPinned, boolean isBlocked);

    List<HotNewsSource> listHotNewsSources();

    Optional<HotNewsSource> findHotNewsSourceByKey(String sourceKey);

    PageResult<PortalAiTool> pageOfficialTools(String keyword, PageQuery query);

    void insertOfficialTool(PortalAiTool tool);

    int updateOfficialTool(String toolId,
                           String expectedName, String expectedUrl, Integer expectedCategory,
                           String expectedTag, Boolean expectedEnabled, Integer expectedSortOrder,
                           String name, String url, Integer category, String tag,
                           Boolean enabled, Integer sortOrder);

    PageResult<HotNewsItem> pageHotNews(Boolean blocked, PageQuery query);

    int updateHotNewsModerationIfCurrent(String newsId, boolean expectedPinned, boolean expectedBlocked,
                                         boolean isPinned, boolean isBlocked);

    int updateHotNewsSourceIfCurrent(String sourceKey, boolean expectedEnabled, int expectedIntervalMinutes,
                                     boolean enabled, int intervalMinutes);

    List<HotNewsItem> listHotNewsForAgent(int limit);

    int blockHotNewsIfCurrent(String newsId, boolean expectedBlocked);

    /** 按 V6 唯一键幂等写入，重复链接不覆盖人工置顶/屏蔽状态。 */
    int upsertHotNews(HotNewsItem item);

    /** 更新单源同步状态；fetchedCount 由 listHotNewsSources 的统计查询返回。 */
    int updateHotNewsSourceStatus(String sourceKey, LocalDateTime syncedAt, Integer status, String lastError);
}
