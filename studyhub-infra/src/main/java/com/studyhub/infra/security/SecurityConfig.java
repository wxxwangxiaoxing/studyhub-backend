package com.studyhub.infra.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.common.auth.RolePolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;
import java.util.List;

/**
 * StudyHub 无状态 JWT + RBAC 安全配置。
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties({
        RateLimitProperties.class,
        RedisSecurityProperties.class,
        AuthCookieProperties.class,
        SwaggerProperties.class
})
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String[] SWAGGER_PATHS = {
            "/swagger-ui/**", "/swagger-ui.html",
            "/v3/api-docs/**", "/v3/api-docs",
            "/v3/api-docs.yaml", "/v3/api-docs.yml", "/v3/api-docs.json"
    };
    private static final String CONTENT_SECURITY_POLICY = String.join(" ",
            "default-src 'self';",
            "script-src 'self' 'unsafe-inline';",
            "style-src 'self' 'unsafe-inline';",
            "img-src 'self' data: blob:;",
            "font-src 'self' data:;",
            "connect-src 'self';",
            "worker-src 'self' blob:;",
            "frame-ancestors 'none';",
            "base-uri 'self';",
            "form-action 'self';",
            "object-src 'none';"
    );
    private static final String PERMISSIONS_POLICY =
            "camera=(), microphone=(), geolocation=(), payment=(), usb=()";

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;
    private final JwtTokenProvider jwtTokenProvider;
    private final ObjectMapper objectMapper;
    private final RateLimitProperties rateLimitProperties;
    private final SwaggerProperties swaggerProperties;

    @Value("${studyhub.cors.allowed-origins}")
    private String[] allowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   ObjectProvider<RateLimitService> rateLimitServiceProvider) throws Exception {
        HttpSecurity configured = http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(JwtAuthenticationFilter.REQUEST_CONTEXT))
                .headers(headers -> {
                    headers.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY));
                    headers.frameOptions(frame -> frame.deny());
                    headers.contentTypeOptions(Customizer.withDefaults());
                    headers.referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN));
                    headers.permissionsPolicyHeader(permissions -> permissions.policy(PERMISSIONS_POLICY));
                    headers.httpStrictTransportSecurity(hsts -> hsts.maxAgeInSeconds(31536000));
                })
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();
                    auth.requestMatchers(new org.springframework.security.web.util.matcher.RegexRequestMatcher(
                            "^/api/v1/users/[0-9]+(?:/(?:followers|following))?$", "GET")).permitAll();
                    auth.requestMatchers(HttpMethod.GET,
                            "/api/v1/documents",
                            "/api/v1/documents/*",
                            "/api/v1/documents/*/comments",
                            "/api/v1/circles",
                            "/api/v1/circles/*",
                            "/api/v1/topics",
                            "/api/v1/topics/*",
                            "/api/v1/topics/*/comments",
                            "/api/v1/users/*/badges/pinned",
                            "/api/v1/users/badges/pinned/batch",
                            "/api/v1/announcements/active",
                            "/api/v1/dicts/*",
                            "/api/v1/portal/tools",
                            "/api/v1/portal/hot-news",
                            "/api/v1/attachments/*/preview",
                            "/api/v1/attachments/*/download"
                    ).permitAll();
                    auth.requestMatchers(
                            "/api/health",
                            "/api/v1/auth/login",
                            "/api/v1/auth/register",
                            "/api/v1/auth/refresh"
                    ).permitAll();
                    if (swaggerProperties.isEnabled()) {
                        auth.requestMatchers(SWAGGER_PATHS).permitAll();
                    } else {
                        auth.requestMatchers(SWAGGER_PATHS).denyAll();
                    }
                    auth.requestMatchers("/actuator/health", "/actuator/health/**").permitAll();
                    auth.requestMatchers("/actuator/info", "/actuator/info/**").authenticated();
                    auth.requestMatchers("/actuator/metrics", "/actuator/metrics/**", "/actuator/prometheus")
                            .hasRole(RolePolicy.ADMIN);
                    auth.requestMatchers("/api/v1/admin/**").hasRole(RolePolicy.ADMIN);
                    auth.anyRequest().authenticated();
                })
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        RateLimitService rateLimitService = rateLimitServiceProvider.getIfAvailable();
        if (rateLimitService != null) {
            configured.addFilterBefore(new AuthRateLimitFilter(
                    rateLimitService, jwtTokenProvider, rateLimitProperties, objectMapper
            ), JwtAuthenticationFilter.class);
        }
        return configured.build();
    }

    @Bean
    public WebMvcConfigurer rateLimitWebMvcConfigurer(ObjectProvider<RateLimitService> rateLimitServiceProvider) {
        RateLimitService rateLimitService = rateLimitServiceProvider.getIfAvailable();
        if (rateLimitService == null) {
            return new WebMvcConfigurer() {
            };
        }
        AiRateLimitInterceptor interceptor = new AiRateLimitInterceptor(
                rateLimitService, rateLimitProperties, objectMapper
        );
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(interceptor).addPathPatterns("/api/v1/ai/**");
            }
        };
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(Arrays.asList(allowedOrigins));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of("X-Request-Id", "Retry-After"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
