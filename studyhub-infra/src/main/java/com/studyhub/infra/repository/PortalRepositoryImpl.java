package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.HotNewsItem;
import com.studyhub.domain.model.HotNewsSource;
import com.studyhub.domain.model.PortalAiTool;
import com.studyhub.domain.port.PortalRepository;
import com.studyhub.infra.mapper.PortalMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PortalRepositoryImpl implements PortalRepository {

    private final PortalMapper portalMapper;

    @Override
    public List<PortalAiTool> listVisibleTools(Long userId, Integer category, String keyword) {
        return portalMapper.selectVisibleTools(userId, category, keyword);
    }

    @Override
    public Optional<PortalAiTool> findToolById(String toolId) {
        return Optional.ofNullable(portalMapper.selectToolById(toolId));
    }

    @Override
    public void insertCustomTool(PortalAiTool tool) {
        portalMapper.insertCustomTool(tool);
    }

    @Override
    public void deleteCustomTool(String toolId, Long ownerId) {
        portalMapper.deleteCustomTool(toolId, ownerId);
    }

    @Override
    public List<String> listPinnedToolIds(Long userId) {
        if (userId == null) return Collections.emptyList();
        return portalMapper.selectPinnedToolIds(userId);
    }

    @Override
    public void pinToolIgnore(Long userId, String toolId) {
        portalMapper.insertPinnedToolIgnore(userId, toolId);
    }

    @Override
    public void unpinTool(Long userId, String toolId) {
        portalMapper.deletePinnedTool(userId, toolId);
    }

    @Override
    public List<HotNewsItem> listActiveHotNews(String sourceKey, int limit) {
        return portalMapper.selectActiveHotNews(sourceKey, limit);
    }

    @Override
    public Optional<HotNewsItem> findHotNewsById(String newsId) {
        return Optional.ofNullable(portalMapper.selectHotNewsById(newsId));
    }

    @Override
    public void updateHotNewsModeration(String newsId, boolean isPinned, boolean isBlocked) {
        portalMapper.updateHotNewsModeration(newsId, isPinned, isBlocked);
    }

    @Override
    public List<HotNewsSource> listHotNewsSources() {
        return portalMapper.selectHotNewsSources();
    }

    @Override
    public Optional<HotNewsSource> findHotNewsSourceByKey(String sourceKey) {
        return Optional.ofNullable(portalMapper.selectHotNewsSourceByKey(sourceKey));
    }

    @Override
    public PageResult<PortalAiTool> pageOfficialTools(String keyword, PageQuery query) {
        String literal = keyword == null ? null : keyword.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_");
        long total = portalMapper.countOfficialTools(literal);
        if (total == 0) return PageResult.empty(query);
        return PageResult.of(portalMapper.selectOfficialTools(literal, query.getOffset(), query.clampSize()), total, query);
    }

    @Override
    public void insertOfficialTool(PortalAiTool tool) {
        portalMapper.insertCustomTool(tool);
    }

    @Override
    public int updateOfficialTool(String toolId,
                                  String expectedName, String expectedUrl, Integer expectedCategory,
                                  String expectedTag, Boolean expectedEnabled, Integer expectedSortOrder,
                                  String name, String url, Integer category, String tag,
                                  Boolean enabled, Integer sortOrder) {
        return portalMapper.updateOfficialTool(toolId, expectedName, expectedUrl, expectedCategory, expectedTag,
                expectedEnabled, expectedSortOrder, name, url, category, tag, enabled, sortOrder);
    }

    @Override
    public PageResult<HotNewsItem> pageHotNews(Boolean blocked, PageQuery query) {
        long total = portalMapper.countHotNews(blocked);
        if (total == 0) return PageResult.empty(query);
        return PageResult.of(portalMapper.selectHotNews(blocked, query.getOffset(), query.clampSize()), total, query);
    }

    @Override
    public int updateHotNewsModerationIfCurrent(String newsId, boolean expectedPinned, boolean expectedBlocked,
                                                boolean isPinned, boolean isBlocked) {
        return portalMapper.updateHotNewsModerationIfCurrent(newsId, expectedPinned, expectedBlocked, isPinned, isBlocked);
    }

    @Override
    public int updateHotNewsSourceIfCurrent(String sourceKey, boolean expectedEnabled, int expectedIntervalMinutes,
                                            boolean enabled, int intervalMinutes) {
        return portalMapper.updateHotNewsSourceIfCurrent(sourceKey, expectedEnabled, expectedIntervalMinutes,
                enabled, intervalMinutes);
    }

    @Override
    public List<HotNewsItem> listHotNewsForAgent(int limit) {
        return portalMapper.selectHotNewsForAgent(limit);
    }

    @Override
    public int blockHotNewsIfCurrent(String newsId, boolean expectedBlocked) {
        return portalMapper.blockHotNewsIfCurrent(newsId, expectedBlocked);
    }

    @Override
    public int upsertHotNews(HotNewsItem item) {
        return portalMapper.upsertHotNews(item);
    }

    @Override
    public int updateHotNewsSourceStatus(String sourceKey, LocalDateTime syncedAt, Integer status,
                                         String lastError) {
        return portalMapper.updateHotNewsSourceStatus(sourceKey, syncedAt, status, lastError);
    }
}
