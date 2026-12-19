package com.nobitech.jansignal.config;

import com.nobitech.jansignal.auth.security.CognitoSecurityProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class SecurityConfig {
        @Bean
        @Order(1)
        @ConditionalOnProperty(prefix = "jansignal.security.cognito", name = "enabled", havingValue = "true")
        SecurityFilterChain cognitoJwtSecurity(
                        HttpSecurity http,
                        @Value("${jansignal.openapi.public-docs-enabled:false}") boolean publicDocsEnabled)
                        throws Exception {
                AccessDeniedHandler forbidden = (request, response, exception) -> response.sendError(403);
                return http
                                .cors(Customizer.withDefaults())
                                .csrf(AbstractHttpConfigurer::disable)
                                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                                .authorizeHttpRequests(auth -> {
                                        auth.requestMatchers(HttpMethod.GET, "/actuator/health",
                                                        "/actuator/health/**",
                                                        "/api/v1/public/languages",
                                                        "/api/v1/public/venues/*",
                                                        "/api/v1/public/venues/*/events",
                                                        "/api/v1/public/venues/*/announcements",
                                                        "/api/v1/public/venues/*/announcements/*",
                                                        "/api/v1/public/venues/*/announcements/*/audio",
                                                        "/api/v1/public/venues/*/announcements/*/audio/status")
                                                        .permitAll();
                                        if (publicDocsEnabled) {
                                                auth.requestMatchers(HttpMethod.GET, "/swagger-ui/**",
                                                                "/swagger-ui.html", "/v3/api-docs",
                                                                "/v3/api-docs/**", "/v3/api-docs.yaml")
                                                                .permitAll();
                                        }
                                        auth.anyRequest().authenticated();
                                })
                                .exceptionHandling(ex -> ex.accessDeniedHandler(forbidden))
                                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                                .build();
        }

        @Bean
        @Order(2)
        @ConditionalOnProperty(prefix = "jansignal.security.cognito", name = "enabled", havingValue = "false", matchIfMissing = true)
        SecurityFilterChain failClosedSecurity(
                        HttpSecurity http,
                        @Value("${jansignal.openapi.public-docs-enabled:false}") boolean publicDocsEnabled)
                        throws Exception {
                AuthenticationEntryPoint unauthorized = (request, response, exception) -> response.sendError(401);
                return http
                                .cors(Customizer.withDefaults())
                                .csrf(AbstractHttpConfigurer::disable)
                                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                                .authorizeHttpRequests(auth -> {
                                        auth.requestMatchers(HttpMethod.GET, "/actuator/health",
                                                        "/actuator/health/**",
                                                        "/api/v1/public/languages",
                                                        "/api/v1/public/venues/*",
                                                        "/api/v1/public/venues/*/events",
                                                        "/api/v1/public/venues/*/announcements",
                                                        "/api/v1/public/venues/*/announcements/*",
                                                        "/api/v1/public/venues/*/announcements/*/audio",
                                                        "/api/v1/public/venues/*/announcements/*/audio/status")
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

        @Bean
        CorsConfigurationSource corsConfigurationSource(ObjectProvider<CognitoSecurityProperties> propertiesProvider) {
                CognitoSecurityProperties properties = propertiesProvider.getIfAvailable(CognitoSecurityProperties::new);
                CorsConfiguration config = new CorsConfiguration();
                List<String> origins = properties.getAllowedOrigins() != null
                                ? properties.getAllowedOrigins().stream()
                                                .filter(o -> o != null && !o.isBlank() && !"*".equals(o.trim()))
                                                .toList()
                                : List.of();
                config.setAllowedOrigins(origins);
                config.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"));
                config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key"));
                config.setAllowCredentials(false);
                config.setMaxAge(3600L);
                UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
                source.registerCorsConfiguration("/api/**", config);
                return source;
        }
}
