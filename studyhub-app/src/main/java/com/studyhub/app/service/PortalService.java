package com.studyhub.app.service;

import com.studyhub.app.dto.admin.AdminHotNewsQuery;
import com.studyhub.app.dto.admin.AdminPortalToolQuery;
import com.studyhub.app.dto.admin.AdminOfficialToolVO;
import com.studyhub.app.dto.admin.SaveOfficialToolRequest;
import com.studyhub.app.dto.admin.UpdateHotNewsSourceRequest;
import com.studyhub.app.dto.admin.UpdateOfficialToolRequest;
import com.studyhub.app.dto.portal.CreateCustomToolRequest;
import com.studyhub.app.dto.portal.HotNewsItemVO;
import com.studyhub.app.dto.portal.HotNewsSourceVO;
import com.studyhub.app.dto.portal.ModerateHotNewsRequest;
import com.studyhub.app.dto.portal.PortalToolVO;
import com.studyhub.app.dto.portal.PortalToolsResponse;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;

import java.util.List;

public interface PortalService {
    PortalToolsResponse listTools(String category, String keyword, AuthenticatedUser currentUser);
    void pinTool(Long userId, String toolId);
    void unpinTool(Long userId, String toolId);
    PortalToolVO createCustomTool(Long userId, CreateCustomToolRequest request);
    void deleteCustomTool(Long userId, String toolId);
    List<HotNewsItemVO> listHotNews(String sourceKey, AuthenticatedUser currentUser);
    List<HotNewsSourceVO> listHotNewsSources();
    HotNewsItemVO moderateHotNews(AuthenticatedUser admin, String newsId, ModerateHotNewsRequest request, String clientIp);

    PageResult<AdminOfficialToolVO> listOfficialTools(AdminPortalToolQuery query);
    AdminOfficialToolVO createOfficialTool(AuthenticatedUser admin, SaveOfficialToolRequest request, String clientIp);
    AdminOfficialToolVO updateOfficialTool(AuthenticatedUser admin, String toolId,
                                           UpdateOfficialToolRequest request, String clientIp);
    PageResult<HotNewsItemVO> listManagedHotNews(AdminHotNewsQuery query);
    HotNewsSourceVO updateHotNewsSource(AuthenticatedUser admin, String sourceKey,
                                        UpdateHotNewsSourceRequest request, String clientIp);
}
