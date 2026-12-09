package com.studyhub.app.service;

import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;

import com.studyhub.app.dto.admin.UpdateOfficialToolRequest;
import com.studyhub.app.dto.portal.CreateCustomToolRequest;
import com.studyhub.app.dto.portal.HotNewsItemVO;
import com.studyhub.app.dto.portal.ModerateHotNewsRequest;
import com.studyhub.app.dto.portal.PortalToolVO;
import com.studyhub.app.dto.portal.PortalToolsResponse;
import com.studyhub.app.service.impl.PortalServiceImpl;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.ReadLaterKind;
import com.studyhub.domain.enums.ToolCategory;
import com.studyhub.domain.model.HotNewsItem;
import com.studyhub.domain.model.PortalAiTool;
import com.studyhub.domain.model.SysAuditLog;
import com.studyhub.domain.model.UserReadLater;
import com.studyhub.domain.port.AuditLogRepository;
import com.studyhub.domain.port.PortalRepository;
import com.studyhub.domain.port.UserGrowthRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PortalServiceTest {

    @Mock
    private PortalRepository portalRepository;
    @Mock
    private UserGrowthRepository userGrowthRepository;
    @Mock
    private AuditLogRepository auditLogRepository;

    private PortalService portalService;

    @BeforeEach
    void setUp() {
        portalService = new PortalServiceImpl(portalRepository, userGrowthRepository, auditLogRepository);
    }

    @Test
    void listToolsMergesPinnedIdsForAuthenticatedUser() {
        PortalAiTool official = PortalAiTool.builder()
                .id("chatgpt")
                .name("ChatGPT")
                .category(ToolCategory.CHAT.getCode())
                .enabled(true)
                .sortOrder(1)
                .build();
        when(portalRepository.listVisibleTools(102L, null, null)).thenReturn(List.of(official));
        when(portalRepository.listPinnedToolIds(102L)).thenReturn(List.of("chatgpt"));

        AuthenticatedUser user = new TestAuthenticatedUser(102L, "chen", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.MEMBER), List.of());
        PortalToolsResponse resp = portalService.listTools("ALL", null, user);

        assertEquals(List.of("chatgpt"), resp.getPinnedToolIds());
        assertTrue(resp.getItems().get(0).getIsPinned());
        assertFalse(resp.getItems().get(0).getIsCustom());
    }

    @Test
    void createAndDeleteCustomToolEnforcesOwnership() {
        CreateCustomToolRequest req = new CreateCustomToolRequest();
        req.setName("My Local RAG");
        req.setCategory("UTILITY");
        req.setUrl("http://localhost:8000");

        PortalToolVO created = portalService.createCustomTool(102L, req);
        assertTrue(created.getIsCustom());
        assertTrue(created.getIsPinned());
        verify(portalRepository).insertCustomTool(any(PortalAiTool.class));
        verify(portalRepository).pinToolIgnore(eq(102L), eq(created.getId()));

        PortalAiTool official = PortalAiTool.builder().id("chatgpt").ownerId(null).build();
        when(portalRepository.findToolById("chatgpt")).thenReturn(Optional.of(official));
        BizException ex = assertThrows(BizException.class, () -> portalService.deleteCustomTool(102L, "chatgpt"));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void partialOfficialToolUpdateDoesNotFailOnNullAuditFields() {
        PortalAiTool tool = PortalAiTool.builder().id("tool-1").name("Tool").url("https://example.com")
                .category(ToolCategory.UTILITY.getCode()).tag("tool").enabled(true).sortOrder(1).build();
        when(portalRepository.findToolById("tool-1")).thenReturn(Optional.of(tool));
        when(portalRepository.updateOfficialTool(eq("tool-1"), eq("Tool"), eq("https://example.com"),
                eq(ToolCategory.UTILITY.getCode()), eq("tool"), eq(true), eq(1), any(), any(), any(), any(), eq(false), any()))
                .thenReturn(1);
        UpdateOfficialToolRequest request = new UpdateOfficialToolRequest();
        request.setEnabled(false);
        AuthenticatedUser admin = new TestAuthenticatedUser(1L, "admin", "jti",
                Instant.now().plusSeconds(60), List.of(RolePolicy.ADMIN), List.of());

        var result = portalService.updateOfficialTool(admin, "tool-1", request, "127.0.0.1");

        assertFalse(result.getIsActive());
        verify(auditLogRepository).insert(any(SysAuditLog.class));
    }

    @Test
    void listHotNewsMarksReadLaterAndAdminModerationAudits() {
        HotNewsItem item = HotNewsItem.builder()
                .id("news-1")
                .sourceKey("GITHUB")
                .title("MCP Server")
                .isPinned(false)
                .isBlocked(false)
                .build();
        when(portalRepository.listActiveHotNews("ALL", 30)).thenReturn(List.of(item));
        when(userGrowthRepository.listReadLater(102L)).thenReturn(List.of(
                UserReadLater.builder().itemKind(ReadLaterKind.NEWS.getCode()).refId("news-1").build()
        ));

        AuthenticatedUser user = new TestAuthenticatedUser(102L, "chen", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.MEMBER), List.of());
        List<HotNewsItemVO> list = portalService.listHotNews("ALL", user);
        assertTrue(list.get(0).getInReadLater());

        when(portalRepository.findHotNewsById("news-1")).thenReturn(Optional.of(item));
        when(portalRepository.updateHotNewsModerationIfCurrent("news-1", false, false, true, false)).thenReturn(1);
        AuthenticatedUser admin = new TestAuthenticatedUser(1L, "admin", "jti", Instant.now().plusSeconds(60), List.of(RolePolicy.ADMIN), List.of());
        ModerateHotNewsRequest modReq = new ModerateHotNewsRequest();
        modReq.setIsPinned(true);

        HotNewsItemVO modVO = portalService.moderateHotNews(admin, "news-1", modReq, "127.0.0.1");
        assertTrue(modVO.getIsPinned());
        verify(portalRepository).updateHotNewsModerationIfCurrent("news-1", false, false, true, false);
        verify(auditLogRepository).insert(any(SysAuditLog.class));
    }
}
