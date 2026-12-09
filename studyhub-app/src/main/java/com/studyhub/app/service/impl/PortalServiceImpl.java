package com.studyhub.app.service.impl;

import com.studyhub.app.dto.admin.AdminHotNewsQuery;
import com.studyhub.app.dto.admin.AdminOfficialToolVO;
import com.studyhub.app.dto.admin.AdminPortalToolQuery;
import com.studyhub.app.dto.admin.SaveOfficialToolRequest;
import com.studyhub.app.dto.admin.UpdateHotNewsSourceRequest;
import com.studyhub.app.dto.admin.UpdateOfficialToolRequest;
import com.studyhub.app.dto.portal.CreateCustomToolRequest;
import com.studyhub.app.dto.portal.HotNewsItemVO;
import com.studyhub.app.dto.portal.HotNewsSourceVO;
import com.studyhub.app.dto.portal.ModerateHotNewsRequest;
import com.studyhub.app.dto.portal.PortalToolVO;
import com.studyhub.app.dto.portal.PortalToolsResponse;
import com.studyhub.app.service.PortalService;
import com.studyhub.app.util.UrlPolicy;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.constant.AdminConstants;
import com.studyhub.common.constant.PortalConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.ReadLaterKind;
import com.studyhub.domain.enums.ToolCategory;
import com.studyhub.domain.model.HotNewsItem;
import com.studyhub.domain.model.HotNewsSource;
import com.studyhub.domain.model.PortalAiTool;
import com.studyhub.domain.model.SysAuditLog;
import com.studyhub.domain.model.UserReadLater;
import com.studyhub.domain.port.AuditLogRepository;
import com.studyhub.domain.port.PortalRepository;
import com.studyhub.domain.port.UserGrowthRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PortalServiceImpl implements PortalService {

    private static final int DEFAULT_HOT_NEWS_LIMIT = 30;
    private final PortalRepository portalRepository;
    private final UserGrowthRepository userGrowthRepository;
    private final AuditLogRepository auditLogRepository;

    @Override
    public PortalToolsResponse listTools(String category, String keyword, AuthenticatedUser currentUser) {
        Long userId = currentUser == null ? null : currentUser.getUserId();
        ToolCategory cat = ToolCategory.fromNameOrNull(category);
        List<PortalAiTool> tools = portalRepository.listVisibleTools(userId, cat == null ? null : cat.getCode(),
                keyword == null ? null : keyword.trim());
        List<String> pinnedIds = userId == null ? Collections.emptyList() : portalRepository.listPinnedToolIds(userId);
        Set<String> pinnedSet = new HashSet<>(pinnedIds);
        return PortalToolsResponse.builder().pinnedToolIds(pinnedIds)
                .items(tools.stream().map(t -> toToolVO(t, pinnedSet.contains(t.getId()))).toList()).build();
    }

    @Override
    public void pinTool(Long userId, String toolId) {
        PortalAiTool tool = portalRepository.findToolById(toolId)
                .filter(t -> Boolean.TRUE.equals(t.getEnabled()))
                .filter(t -> t.getOwnerId() == null || t.getOwnerId().equals(userId))
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, PortalConstants.MSG_TOOL_NOT_FOUND));
        portalRepository.pinToolIgnore(userId, tool.getId());
    }

    @Override
    public void unpinTool(Long userId, String toolId) {
        portalRepository.unpinTool(userId, toolId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PortalToolVO createCustomTool(Long userId, CreateCustomToolRequest request) {
        ToolCategory category = ToolCategory.fromNameOrNull(request.getCategory());
        if (category == null) throw new BizException(ErrorCode.BAD_REQUEST, PortalConstants.MSG_INVALID_TOOL_CATEGORY);
        String url = UrlPolicy.requireHttpUrl(request.getUrl(), "工具地址必须是有效的 HTTP/HTTPS URL");
        PortalAiTool tool = PortalAiTool.builder().id("tool-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12))
                .ownerId(userId).name(request.getName().trim()).category(category.getCode())
                .tag(request.getTag() == null ? "" : request.getTag().trim())
                .description(request.getDescription() == null ? "" : request.getDescription().trim())
                .url(url).enabled(true).sortOrder(1000).createdAt(LocalDateTime.now()).build();
        portalRepository.insertCustomTool(tool);
        portalRepository.pinToolIgnore(userId, tool.getId());
        return toToolVO(tool, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteCustomTool(Long userId, String toolId) {
        PortalAiTool tool = portalRepository.findToolById(toolId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, PortalConstants.MSG_TOOL_NOT_FOUND));
        if (tool.getOwnerId() == null || !tool.getOwnerId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, PortalConstants.MSG_TOOL_FORBIDDEN);
        }
        portalRepository.unpinTool(userId, toolId);
        portalRepository.deleteCustomTool(toolId, userId);
    }

    @Override
    public List<HotNewsItemVO> listHotNews(String sourceKey, AuthenticatedUser currentUser) {
        List<HotNewsItem> news = portalRepository.listActiveHotNews(sourceKey, DEFAULT_HOT_NEWS_LIMIT);
        if (news.isEmpty()) return Collections.emptyList();
        Set<String> readLater = currentUser == null ? Collections.emptySet()
                : userGrowthRepository.listReadLater(currentUser.getUserId()).stream()
                .filter(rl -> Integer.valueOf(ReadLaterKind.NEWS.getCode()).equals(rl.getItemKind()))
                .map(UserReadLater::getRefId).collect(Collectors.toSet());
        return news.stream().map(n -> toHotNewsVO(n, readLater.contains(n.getId()))).toList();
    }

    @Override
    public List<HotNewsSourceVO> listHotNewsSources() {
        return portalRepository.listHotNewsSources().stream().map(this::toSourceVO).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public HotNewsItemVO moderateHotNews(AuthenticatedUser admin, String newsId,
                                         ModerateHotNewsRequest request, String clientIp) {
        HotNewsItem existing = portalRepository.findHotNewsById(newsId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, PortalConstants.MSG_HOT_NEWS_NOT_FOUND));
        boolean oldPinned = Boolean.TRUE.equals(existing.getIsPinned());
        boolean oldBlocked = Boolean.TRUE.equals(existing.getIsBlocked());
        boolean nextPinned = request.getIsPinned() == null ? oldPinned : request.getIsPinned();
        boolean nextBlocked = request.getIsBlocked() == null ? oldBlocked : request.getIsBlocked();
        int updated = portalRepository.updateHotNewsModerationIfCurrent(newsId, oldPinned, oldBlocked, nextPinned, nextBlocked);
        if (updated == 0) throw new BizException(ErrorCode.CONFLICT, "热榜条目状态已变更，请刷新后重试");
        existing.setIsPinned(nextPinned);
        existing.setIsBlocked(nextBlocked);
        audit(admin, PortalConstants.ACTION_HOT_NEWS_MOD, "HOT_NEWS:" + newsId,
                Map.of("isPinned", oldPinned, "isBlocked", oldBlocked),
                Map.of("isPinned", nextPinned, "isBlocked", nextBlocked), clientIp);
        return toHotNewsVO(existing, false);
    }

    @Override
    public PageResult<AdminOfficialToolVO> listOfficialTools(AdminPortalToolQuery query) {
        PageResult<PortalAiTool> page = portalRepository.pageOfficialTools(query.getKeyword(), query);
        List<AdminOfficialToolVO> items = page.getItems().stream().map(this::toAdminToolVO).toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminOfficialToolVO createOfficialTool(AuthenticatedUser admin, SaveOfficialToolRequest request, String clientIp) {
        ToolCategory category = ToolCategory.fromNameOrNull(request.getCategory());
        if (category == null) throw new BizException(ErrorCode.BAD_REQUEST, PortalConstants.MSG_INVALID_TOOL_CATEGORY);
        validateHttpUrl(request.getUrl());
        boolean active = request.getIsActive() == null || request.getIsActive();
        PortalAiTool tool = PortalAiTool.builder().id("tool-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12))
                .name(request.getName().trim()).category(category.getCode()).tag(request.getTag() == null ? "" : request.getTag().trim())
                .description("").url(request.getUrl().trim()).enabled(active)
                .sortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder()).createdAt(LocalDateTime.now()).build();
        portalRepository.insertOfficialTool(tool);
        audit(admin, AdminConstants.ACTION_PORTAL_TOOL, "PORTAL_TOOL:" + tool.getId(), null,
                Map.of("name", tool.getName(), "url", tool.getUrl(), "enabled", tool.getEnabled(), "sortOrder", tool.getSortOrder()), clientIp);
        return toAdminToolVO(tool);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminOfficialToolVO updateOfficialTool(AuthenticatedUser admin, String toolId,
                                                  UpdateOfficialToolRequest request, String clientIp) {
        if (request.getName() == null && request.getUrl() == null && request.getCategory() == null
                && request.getTag() == null && request.getEnabled() == null && request.getSortOrder() == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "至少指定一个需要更新的字段");
        }
        PortalAiTool tool = portalRepository.findToolById(toolId)
                .filter(t -> t.getOwnerId() == null)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, PortalConstants.MSG_TOOL_NOT_FOUND));
        ToolCategory category = request.getCategory() == null ? null : ToolCategory.fromNameOrNull(request.getCategory());
        if (category == null && request.getCategory() != null) {
            throw new BizException(ErrorCode.BAD_REQUEST, PortalConstants.MSG_INVALID_TOOL_CATEGORY);
        }
        if (request.getUrl() != null) validateHttpUrl(request.getUrl());
        int updated = portalRepository.updateOfficialTool(toolId, tool.getName(), tool.getUrl(), tool.getCategory(), tool.getTag(),
                tool.getEnabled(), tool.getSortOrder(), request.getName() == null ? null : request.getName().trim(),
                request.getUrl() == null ? null : request.getUrl().trim(), category == null ? null : category.getCode(),
                request.getTag() == null ? null : request.getTag().trim(), request.getEnabled(), request.getSortOrder());
        if (updated == 0) throw new BizException(ErrorCode.CONFLICT, "工具配置已变更，请刷新后重试");
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("name", request.getName() == null ? tool.getName() : request.getName().trim());
        after.put("url", request.getUrl() == null ? tool.getUrl() : request.getUrl().trim());
        after.put("enabled", request.getEnabled() == null ? tool.getEnabled() : request.getEnabled());
        after.put("sortOrder", request.getSortOrder() == null ? tool.getSortOrder() : request.getSortOrder());
        audit(admin, AdminConstants.ACTION_PORTAL_TOOL, "PORTAL_TOOL:" + toolId,
                Map.of("name", tool.getName(), "url", tool.getUrl(), "enabled", tool.getEnabled(), "sortOrder", tool.getSortOrder()),
                after, clientIp);
        if (request.getName() != null) tool.setName(request.getName().trim());
        if (request.getUrl() != null) tool.setUrl(request.getUrl().trim());
        if (category != null) tool.setCategory(category.getCode());
        if (request.getTag() != null) tool.setTag(request.getTag().trim());
        if (request.getEnabled() != null) tool.setEnabled(request.getEnabled());
        if (request.getSortOrder() != null) tool.setSortOrder(request.getSortOrder());
        return toAdminToolVO(tool);
    }

    @Override
    public PageResult<HotNewsItemVO> listManagedHotNews(AdminHotNewsQuery query) {
        Boolean blocked = parseHotNewsStatus(query.getStatus());
        PageResult<HotNewsItem> page = portalRepository.pageHotNews(blocked, query);
        List<HotNewsItemVO> items = page.getItems().stream().map(n -> toHotNewsVO(n, false)).toList();
        return PageResult.of(items, page.getTotal(), page.getPage(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public HotNewsSourceVO updateHotNewsSource(AuthenticatedUser admin, String sourceKey,
                                               UpdateHotNewsSourceRequest request, String clientIp) {
        HotNewsSource source = portalRepository.findHotNewsSourceByKey(sourceKey)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "热榜数据源不存在"));
        boolean previousEnabled = Boolean.TRUE.equals(source.getEnabled());
        int previousInterval = source.getIntervalMinutes();
        int updated = portalRepository.updateHotNewsSourceIfCurrent(sourceKey, previousEnabled,
                previousInterval, request.getEnabled(), request.getIntervalMinutes());
        if (updated == 0) throw new BizException(ErrorCode.CONFLICT, "数据源配置已变更，请刷新后重试");
        source.setEnabled(request.getEnabled());
        source.setIntervalMinutes(request.getIntervalMinutes());
        audit(admin, AdminConstants.ACTION_HOT_NEWS_SOURCE, "HOT_NEWS_SOURCE:" + sourceKey,
                Map.of("enabled", previousEnabled, "intervalMinutes", previousInterval),
                Map.of("enabled", request.getEnabled(), "intervalMinutes", request.getIntervalMinutes()), clientIp);
        return toSourceVO(source);
    }

    private PortalToolVO toToolVO(PortalAiTool t, boolean isPinned) {
        return PortalToolVO.builder().id(t.getId()).name(t.getName()).category(ToolCategory.fromCode(t.getCategory()).name())
                .tag(t.getTag()).description(t.getDescription()).url(t.getUrl()).enabled(Boolean.TRUE.equals(t.getEnabled()))
                .isCustom(t.getOwnerId() != null).isPinned(isPinned).sortOrder(t.getSortOrder()).build();
    }

    private AdminOfficialToolVO toAdminToolVO(PortalAiTool t) {
        return AdminOfficialToolVO.builder().id(t.getId()).name(t.getName()).category(ToolCategory.fromCode(t.getCategory()).name())
                .tag(t.getTag()).url(t.getUrl()).isActive(Boolean.TRUE.equals(t.getEnabled())).enabled(Boolean.TRUE.equals(t.getEnabled()))
                .sortOrder(t.getSortOrder()).build();
    }

    private HotNewsItemVO toHotNewsVO(HotNewsItem n, boolean inReadLater) {
        return HotNewsItemVO.builder().id(n.getId()).sourceKey(n.getSourceKey()).sourceLabel(n.getSourceLabel())
                .title(n.getTitle()).aiSummary(n.getAiSummary()).tag(n.getTag()).heatText(n.getHeatText()).url(n.getUrl())
                .isPinned(Boolean.TRUE.equals(n.getIsPinned())).isBlocked(Boolean.TRUE.equals(n.getIsBlocked()))
                .inReadLater(inReadLater).publishedAt(n.getPublishedAt()).build();
    }

    private HotNewsSourceVO toSourceVO(HotNewsSource source) {
        return HotNewsSourceVO.builder().id(source.getId()).name(source.getName()).key(source.getSourceKey())
                .sourceKey(source.getSourceKey()).sourceType(source.getSourceType())
                .sourceUrl(source.getSourceUrl()).maxItems(source.getMaxItems())
                .enabled(Boolean.TRUE.equals(source.getEnabled())).intervalMinutes(source.getIntervalMinutes())
                .lastSyncAt(source.getLastSyncAt()).lastError(source.getLastError()).lastStatus(switch (source.getLastStatus() == null ? -1 : source.getLastStatus()) {
                    case 0 -> "OK";
                    case 1 -> "WARN";
                    case 2 -> "ERROR";
                    default -> "UNKNOWN";
                }).fetchedCount(source.getFetchedCount() == null ? 0 : source.getFetchedCount()).build();
    }

    private Boolean parseHotNewsStatus(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) return null;
        if ("ACTIVE".equalsIgnoreCase(status)) return false;
        if ("BLOCKED".equalsIgnoreCase(status)) return true;
        throw new BizException(ErrorCode.BAD_REQUEST, "不支持的热榜状态");
    }

    private void validateHttpUrl(String url) {
        UrlPolicy.requireHttpUrl(url, "工具地址必须是有效的 HTTP/HTTPS URL");
    }

    private void audit(AuthenticatedUser admin, String action, String target, Object before, Object after, String clientIp) {
        auditLogRepository.insert(SysAuditLog.builder().id("aud-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14))
                .operatorId(admin.getUserId()).actionType(action).target(target)
                .detail("before=" + before + ", after=" + after).clientIp(clientIp == null ? "" : clientIp)
                .createdAt(LocalDateTime.now()).build());
    }
}
