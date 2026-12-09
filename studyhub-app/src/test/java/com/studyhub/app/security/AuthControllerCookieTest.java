package com.studyhub.app.security;

import com.studyhub.app.controller.AuthController;
import com.studyhub.app.dto.auth.LoginRequest;
import com.studyhub.app.dto.auth.TokenResponse;
import com.studyhub.app.service.AuthService;
import com.studyhub.infra.security.AuthCookieProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthControllerCookieTest {

    @Test
    void refreshCookieIsSecureByDefault() {
        String setCookie = loginAndReadCookie(new AuthCookieProperties());

        assertTrue(setCookie.contains("Secure"));
        assertTrue(setCookie.contains("HttpOnly"));
        assertTrue(setCookie.contains("Max-Age=604800"));
        assertTrue(setCookie.contains("SameSite=Strict"));
        assertTrue(setCookie.contains("Path=/api/v1/auth"));
    }

    @Test
    void refreshCookieCanBeExplicitlyDisabledForLocalHttpDevelopment() {
        AuthCookieProperties properties = new AuthCookieProperties();
        properties.setCookieSecure(false);

        String setCookie = loginAndReadCookie(properties);

        assertFalse(setCookie.contains("Secure"));
        assertTrue(setCookie.contains("HttpOnly"));
        assertTrue(setCookie.contains("Max-Age=604800"));
        assertTrue(setCookie.contains("SameSite=Strict"));
        assertTrue(setCookie.contains("Path=/api/v1/auth"));
    }

    private String loginAndReadCookie(AuthCookieProperties properties) {
        AuthService authService = mock(AuthService.class);
        AuthController controller = new AuthController(authService, properties);
        LoginRequest request = new LoginRequest();
        request.setAccount("alice");
        request.setPassword("secret123");
        when(authService.login(any(), any(), any())).thenReturn(TokenResponse.builder()
                .accessToken("access")
                .refreshToken("refresh")
                .expiresIn(900)
                .refreshExpiresIn(604800)
                .build());
        MockHttpServletRequest httpRequest = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.login(request, httpRequest, response);

        return response.getHeader(HttpHeaders.SET_COOKIE);
    }
}
