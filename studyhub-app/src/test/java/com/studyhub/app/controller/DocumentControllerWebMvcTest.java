package com.studyhub.app.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.doc.DocumentDetailVO;
import com.studyhub.app.dto.doc.DocumentListItemVO;
import com.studyhub.app.dto.doc.SaveDocumentRequest;
import com.studyhub.app.exception.GlobalExceptionHandler;
import com.studyhub.app.service.DocumentService;
import com.studyhub.common.api.PageResult;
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

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = DocumentController.class)
@ContextConfiguration(classes = DocumentControllerWebMvcTest.TestApp.class)
@Import({
        DocumentController.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        DocumentControllerWebMvcTest.JwtTestConfig.class
})
class DocumentControllerWebMvcTest {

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
    private DocumentService documentService;

    @MockitoBean
    private TokenBlacklistService tokenBlacklistService;

    @Test
    void publicListDocumentsWorksWithoutAuth() throws Exception {
        when(documentService.listDocuments(any(), any())).thenReturn(
                PageResult.of(List.of(DocumentListItemVO.builder().id("doc-1").title("Test Doc").build()), 1L, 1, 10)
        );

        mockMvc.perform(get("/api/v1/documents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.items[0].id").value("doc-1"));
    }

    @Test
    void createDocumentAllowsMemberAndAuthorAndRejectsAnonymous() throws Exception {
        SaveDocumentRequest req = new SaveDocumentRequest();
        req.setTitle("Doc Title");
        req.setCategory("后端架构");
        req.setStatus("PUBLISHED");
        req.setContentMd("# Content");

        mockMvc.perform(post("/api/v1/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        String memberToken = jwtTokenProvider.generateAccessToken(2L, "bob", List.of(RolePolicy.MEMBER), List.of("doc:read", "doc:write")).token();
        when(documentService.createDocument(any(), any()))
                .thenReturn(DocumentDetailVO.builder().id("doc-new").title("Doc Title").status("PUBLISHED").build());

        mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.id").value("doc-new"));

        String authorToken = jwtTokenProvider.generateAccessToken(101L, "lin", List.of(RolePolicy.AUTHOR), List.of("doc:write")).token();
        mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + authorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.id").value("doc-new"));
    }

    @Test
    void privateDocumentRevisionEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/documents/doc-1/revisions"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/documents/doc-1/revisions/1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/documents/doc-1/revisions/1/restore"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void likeDocumentRequiresAuthentication() throws Exception {
        mockMvc.perform(put("/api/v1/documents/doc-1/like"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
