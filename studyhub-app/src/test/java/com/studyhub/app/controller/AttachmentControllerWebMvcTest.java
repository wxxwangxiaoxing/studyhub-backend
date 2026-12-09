package com.studyhub.app.controller;

import com.studyhub.app.dto.attachment.AttachmentAccessVO;
import com.studyhub.app.dto.attachment.ChunkUploadResponse;
import com.studyhub.app.dto.attachment.InitUploadResponse;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.service.AttachmentDownloadTicketService;
import com.studyhub.app.service.AttachmentService;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.port.TokenBlacklistService;
import com.studyhub.domain.port.RoleRepository;
import com.studyhub.domain.port.UserRepository;
import com.studyhub.domain.model.SysRole;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.enums.UserStatus;
import com.studyhub.infra.security.JwtAuthenticationFilter;
import com.studyhub.infra.security.JwtProperties;
import com.studyhub.infra.security.JwtTokenProvider;
import com.studyhub.infra.security.RestAccessDeniedHandler;
import com.studyhub.infra.security.RestAuthenticationEntryPoint;
import com.studyhub.infra.security.SecurityConfig;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AttachmentController.class)
@ContextConfiguration(classes = AttachmentControllerWebMvcTest.TestApp.class)
@Import({
        AttachmentController.class,
        AttachmentDownloadTicketService.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        AttachmentControllerWebMvcTest.JwtTestConfig.class
})
class AttachmentControllerWebMvcTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class})
    static class TestApp {
    }

    @TestConfiguration
    static class JwtTestConfig {
        @Bean
        JwtProperties jwtProperties() {
            JwtProperties props = new JwtProperties();
            props.setSecret("test-jwt-secret-at-least-32-bytes-long-123456");
            props.setAccessExpirationSeconds(900);
            props.setRefreshExpirationSeconds(604800);
            return props;
        }

        @Bean
        JwtTokenProvider jwtTokenProvider(JwtProperties props) {
            return new JwtTokenProvider(props);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private AttachmentService attachmentService;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private RoleRepository roleRepository;

    @BeforeEach
    void stubCurrentAccounts() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(
                SysUser.builder().id(1L).username("lin").status(UserStatus.ACTIVE.getCode()).build()));
        when(userRepository.findById(2L)).thenReturn(Optional.of(
                SysUser.builder().id(2L).username("bob").status(UserStatus.ACTIVE.getCode()).build()));
        when(roleRepository.findRolesByUserId(1L)).thenReturn(List.of(SysRole.builder().roleCode(RolePolicy.AUTHOR).build()));
        when(roleRepository.findRolesByUserId(2L)).thenReturn(List.of(SysRole.builder().roleCode(RolePolicy.MEMBER).build()));
    }

    @Test
    void uploadImagesRequiresAuthorOrAdmin() throws Exception {
        MockMultipartFile file = new MockMultipartFile("files", "test.png", "image/png", new byte[]{1, 2, 3, 4});
        String memberToken = jwtTokenProvider.generateAccessToken(2L, "bob", List.of(RolePolicy.MEMBER), List.of()).token();

        mockMvc.perform(multipart("/api/v1/uploads/images")
                        .file(file)
                        .param("docId", "doc-1")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void previewSetsNosniffAndInlineDisposition() throws Exception {
        AttachmentAccessVO att = AttachmentAccessVO.builder()
                .objectKey("obj-1.pdf")
                .fileName("guide.pdf")
                .mimeType("application/pdf")
                .sizeBytes(5L)
                .build();
        when(attachmentService.getForPreview("att-1", null)).thenReturn(att);
        when(attachmentService.openStream("obj-1.pdf"))
                .thenReturn(new ByteArrayInputStream("%PDF-".getBytes(StandardCharsets.UTF_8)));

        mockMvc.perform(get("/api/v1/attachments/att-1/preview"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andExpect(content().string("%PDF-"));
    }

    @Test
    void uploadEndpointsForwardIdempotencyAndChecksumHeadersAndSupportCancel() throws Exception {
        String authorToken = jwtTokenProvider.generateAccessToken(1L, "lin", List.of(RolePolicy.AUTHOR), List.of()).token();
        when(attachmentService.initChunkUpload(any(), any(), eq("idem-1")))
                .thenReturn(InitUploadResponse.builder().uploadId("upl-1").build());
        when(attachmentService.uploadChunk(any(), eq("upl-1"), eq(0), any(),
                eq("a".repeat(64)))).thenReturn(ChunkUploadResponse.builder().received(true).build());

        mockMvc.perform(post("/api/v1/uploads/init")
                        .header("Authorization", "Bearer " + authorToken)
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"docId\":\"doc-1\",\"fileName\":\"guide.pdf\",\"sizeBytes\":18}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uploadId").value("upl-1"));

        mockMvc.perform(put("/api/v1/uploads/upl-1/chunks/0")
                        .header("Authorization", "Bearer " + authorToken)
                        .header("X-Chunk-SHA256", "a".repeat(64))
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .content("%PDF-1.4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.received").value(true));

        mockMvc.perform(delete("/api/v1/uploads/upl-1")
                        .header("Authorization", "Bearer " + authorToken))
                .andExpect(status().isOk());
        verify(attachmentService).cancelUpload(any(), eq("upl-1"));
    }

    @Test
    void expiredUploadStatusMapsToHttp410() throws Exception {
        String authorToken = jwtTokenProvider.generateAccessToken(1L, "lin", List.of(RolePolicy.AUTHOR), List.of()).token();
        when(attachmentService.getUploadStatus(any(), eq("upl-expired")))
                .thenThrow(new BizException(ErrorCode.GONE, "上传会话已过期"));

        mockMvc.perform(get("/api/v1/uploads/upl-expired/status")
                        .header("Authorization", "Bearer " + authorToken))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("GONE"));
    }

    @Test
    void downloadSupportsHttp206Range() throws Exception {
        AttachmentAccessVO att = AttachmentAccessVO.builder()
                .objectKey("obj-2.zip")
                .fileName("pkg.zip")
                .mimeType("application/zip")
                .sizeBytes(10L)
                .requiresAuth(true)
                .build();
        String memberToken = jwtTokenProvider.generateAccessToken(2L, "bob", List.of(RolePolicy.MEMBER), List.of()).token();

        when(attachmentService.getForDownload(org.mockito.ArgumentMatchers.eq("att-2"), org.mockito.ArgumentMatchers.any()))
                .thenReturn(att);
        when(attachmentService.openRangeStream("obj-2.zip", 0L, 5L))
                .thenReturn(new ByteArrayInputStream("01234".getBytes(StandardCharsets.UTF_8)));

        mockMvc.perform(get("/api/v1/attachments/att-2/download")
                        .header("Authorization", "Bearer " + memberToken)
                        .header(HttpHeaders.RANGE, "bytes=0-4"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 0-4/10"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().string("01234"));
    }

    @Test
    void browserDownloadUsesScopedCookieAndRechecksPermissionOnResume() throws Exception {
        String hash = "a".repeat(64);
        String etag = "\"" + hash + "\"";
        AttachmentAccessVO att = AttachmentAccessVO.builder().objectKey("obj.zip").fileName("pkg.zip")
                .sizeBytes(10L).sha256(hash).requiresAuth(true).build();
        String token = jwtTokenProvider.generateAccessToken(2L, "bob", List.of(RolePolicy.MEMBER), List.of()).token();
        when(attachmentService.getForDownload(eq("att-1"), any(AuthenticatedUser.class))).thenReturn(att);
        when(attachmentService.openStream("obj.zip"))
                .thenAnswer(invocation -> new ByteArrayInputStream("0123456789".getBytes(StandardCharsets.UTF_8)));
        when(attachmentService.openRangeStream("obj.zip", 5L, 5L))
                .thenReturn(new ByteArrayInputStream("56789".getBytes(StandardCharsets.UTF_8)));
        when(attachmentService.getForDownload(eq("att-2"), isNull())).thenThrow(new BizException(ErrorCode.UNAUTHORIZED));

        mockMvc.perform(post("/api/v1/attachments/att-1/download-ticket")).andExpect(status().isUnauthorized());
        Cookie cookie = mockMvc.perform(post("/api/v1/attachments/att-1/download-ticket")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(cookie().path(AttachmentDownloadTicketService.COOKIE_NAME, "/api/v1/attachments/att-1/download"))
                .andExpect(cookie().httpOnly(AttachmentDownloadTicketService.COOKIE_NAME, true))
                .andExpect(cookie().secure(AttachmentDownloadTicketService.COOKIE_NAME, true))
                .andReturn().getResponse().getCookie(AttachmentDownloadTicketService.COOKIE_NAME);

        mockMvc.perform(get("/api/v1/attachments/att-1/download").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, etag))
                .andExpect(content().string("0123456789"));
        mockMvc.perform(get("/api/v1/attachments/att-1/download").cookie(cookie)
                        .header(HttpHeaders.RANGE, "bytes=5-").header(HttpHeaders.IF_RANGE, etag))
                .andExpect(status().isPartialContent())
                .andExpect(content().string("56789"));
        mockMvc.perform(get("/api/v1/attachments/att-1/download").cookie(cookie)
                        .header(HttpHeaders.RANGE, "bytes=5-").header(HttpHeaders.IF_RANGE, "\"different\""))
                .andExpect(status().isOk())
                .andExpect(content().string("0123456789"));
        mockMvc.perform(get("/api/v1/attachments/att-2/download").cookie(cookie))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/attachments/att-1/download-ticket")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cookie.getValue()))
                .andExpect(status().isUnauthorized());

        when(attachmentService.getForDownload(eq("att-1"), any(AuthenticatedUser.class)))
                .thenThrow(new BizException(ErrorCode.FORBIDDEN));
        mockMvc.perform(get("/api/v1/attachments/att-1/download").cookie(cookie)
                        .header(HttpHeaders.RANGE, "bytes=5-"))
                .andExpect(status().isForbidden());
    }

    @Test
    void browserDownloadRejectsExpiredOrLoggedOutCredentials() throws Exception {
        when(attachmentService.getForDownload(eq("att-1"), isNull())).thenThrow(new BizException(ErrorCode.UNAUTHORIZED));
        String expired = jwtTokenProvider.generateAttachmentDownloadToken(2L, "expired", "att-1", Instant.now().minusSeconds(2));
        String revoked = jwtTokenProvider.generateAttachmentDownloadToken(2L, "revoked", "att-1", Instant.now().plusSeconds(60));
        when(tokenBlacklistService.isBlacklisted("revoked")).thenReturn(true);

        for (String token : List.of(expired, revoked)) {
            mockMvc.perform(get("/api/v1/attachments/att-1/download")
                            .cookie(new Cookie(AttachmentDownloadTicketService.COOKIE_NAME, token)))
                    .andExpect(status().isUnauthorized());
        }
        verify(attachmentService, never()).openStream(any());
    }
}
