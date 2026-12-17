package com.nobitech.jansignal.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
        @Bean
        @Order(1)
        @ConditionalOnProperty(name = "spring.security.oauth2.resourceserver.jwt.issuer-uri")
        SecurityFilterChain cognitoJwtSecurity(
                        HttpSecurity http,
                        @Value("${jansignal.openapi.public-docs-enabled:false}") boolean publicDocsEnabled)
                        throws Exception {
                return http
                                .csrf(AbstractHttpConfigurer::disable)
                                .authorizeHttpRequests(auth -> {
                                        auth.requestMatchers(HttpMethod.GET, "/actuator/health",
                                                        "/actuator/health/**",
                                                        "/api/v1/public/venues/*",
                                                        "/api/v1/public/venues/*/announcements",
                                                        "/api/v1/public/venues/*/announcements/*")
                                                        .permitAll();
                                        if (publicDocsEnabled) {
                                                auth.requestMatchers(HttpMethod.GET, "/swagger-ui/**",
                                                                "/swagger-ui.html", "/v3/api-docs",
                                                                "/v3/api-docs/**", "/v3/api-docs.yaml")
                                                                .permitAll();
                                        }
                                        auth.anyRequest().authenticated();
                                })
                                // Enables JWT bearer token validation when a trusted issuer is configured.
                                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                                .build();
        }

        @Bean
        @Order(2)
        @ConditionalOnProperty(name = "spring.security.oauth2.resourceserver.jwt.issuer-uri", matchIfMissing = true)
        SecurityFilterChain failClosedSecurity(
                        HttpSecurity http,
                        @Value("${jansignal.openapi.public-docs-enabled:false}") boolean publicDocsEnabled)
                        throws Exception {
                AuthenticationEntryPoint unauthorized = (request, response, exception) -> response.sendError(401);
                return http
                                .csrf(AbstractHttpConfigurer::disable)
                                .authorizeHttpRequests(auth -> {
                                        auth.requestMatchers(HttpMethod.GET, "/actuator/health",
                                                        "/actuator/health/**",
                                                        "/api/v1/public/venues/*",
                                                        "/api/v1/public/venues/*/announcements",
                                                        "/api/v1/public/venues/*/announcements/*")
                                                        .permitAll();
                                        if (publicDocsEnabled) {
                                                auth.requestMatchers(HttpMethod.GET, "/swagger-ui/**",
                                                                "/swagger-ui.html", "/v3/api-docs",
                                                                "/v3/api-docs/**", "/v3/api-docs.yaml")
                                                                .permitAll();
                                        }
                                        auth.anyRequest().authenticated();
                                })
                                .exceptionHandling(ex -> ex.authenticationEntryPoint(unauthorized))
                                .build();
        }
}
