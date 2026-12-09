package com.studyhub.app.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.comment.CommentVO;
import com.studyhub.app.dto.comment.CreateCommentRequest;
import com.studyhub.app.dto.notification.UnreadCountVO;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.service.CommentService;
import com.studyhub.app.service.NotificationService;
import com.studyhub.app.service.NotificationSseHub;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.domain.port.TokenBlacklistService;
import com.studyhub.infra.security.JwtAuthenticationFilter;
import com.studyhub.infra.security.JwtProperties;
import com.studyhub.infra.security.JwtTokenProvider;
import com.studyhub.infra.security.RestAccessDeniedHandler;
import com.studyhub.infra.security.RestAuthenticationEntryPoint;
import com.studyhub.infra.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {CommentController.class, NotificationController.class})
@ContextConfiguration(classes = CommentAndNotificationWebMvcTest.TestApp.class)
@Import({
        CommentController.class,
        NotificationController.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        CommentAndNotificationWebMvcTest.JwtTestConfig.class
})
class CommentAndNotificationWebMvcTest {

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
    private ObjectMapper objectMapper;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private CommentService commentService;

    @MockitoBean
    private NotificationService notificationService;

    @MockitoBean
    private NotificationSseHub notificationSseHub;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @Test
    void documentCommentsListIsPublicAndCreateRequiresAuth() throws Exception {
        when(commentService.listDocumentComments(eq("doc-1"), any())).thenReturn(List.of(
                CommentVO.builder().id("cmt-1").content("Hi").build()
        ));

        mockMvc.perform(get("/api/v1/documents/doc-1/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data[0].id").value("cmt-1"));

        CreateCommentRequest req = new CreateCommentRequest();
        req.setContent("Nice post");
        mockMvc.perform(post("/api/v1/documents/doc-1/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        String token = jwtTokenProvider.generateAccessToken(102L, "chen", List.of(RolePolicy.MEMBER), List.of()).token();
        when(commentService.createDocumentComment(any(), eq("doc-1"), any()))
                .thenReturn(CommentVO.builder().id("cmt-new").content("Nice post").build());

        mockMvc.perform(post("/api/v1/documents/doc-1/comments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.id").value("cmt-new"));
    }

    @Test
    void notificationsRequireAuthAndSupportUnreadAndReadAll() throws Exception {
        mockMvc.perform(get("/api/v1/notifications/unread-count"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(get("/api/v1/notifications/stream"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        String token = jwtTokenProvider.generateAccessToken(101L, "lin", List.of(RolePolicy.AUTHOR), List.of()).token();
        when(notificationService.getUnreadCount(101L))
                .thenReturn(UnreadCountVO.builder().total(2L).byCategory(Map.of("INTERACTION", 2L)).build());

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));

        when(notificationService.markAllRead(101L, "ALL")).thenReturn(2);
        mockMvc.perform(patch("/api/v1/notifications/read-all")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedCount").value(2));
    }

    @Test
    void notificationStreamUsesAuthenticatedUserAndEventStreamMediaType() throws Exception {
        String token = jwtTokenProvider.generateAccessToken(101L, "lin", List.of(RolePolicy.AUTHOR), List.of()).token();
        when(notificationService.getUnreadCount(101L))
                .thenReturn(UnreadCountVO.builder().total(2L).byCategory(Map.of()).build());
        SseEmitter emitter = new SseEmitter();
        emitter.send(SseEmitter.event().name("connected").data("{\"userId\":101}"));
        emitter.send(SseEmitter.event().name("unread-count").data("{\"unreadCount\":2}"));
        emitter.complete();
        when(notificationSseHub.connect(101L, 2L)).thenReturn(emitter);

        mockMvc.perform(get("/api/v1/notifications/stream")
                        .header("Authorization", "Bearer " + token)
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(header().string("Cache-Control", "no-cache"))
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andExpect(content().string(containsString("event:connected")))
                .andExpect(content().string(containsString("event:unread-count")));

        verify(notificationSseHub).connect(101L, 2L);
    }
}
