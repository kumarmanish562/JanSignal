package com.nobitech.jansignal.config;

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
        SecurityFilterChain cognitoJwtSecurity(HttpSecurity http) throws Exception {
                return http
                                .csrf(AbstractHttpConfigurer::disable)
                                .authorizeHttpRequests(auth -> auth
                                                .requestMatchers(HttpMethod.GET, "/actuator/health",
                                                                "/actuator/health/**")
                                                .permitAll()
                                                .anyRequest().authenticated())
                                // Enables JWT bearer token validation when a trusted issuer is configured.
                                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                                .build();
        }

        @Bean
        @Order(2)
        @ConditionalOnProperty(name = "spring.security.oauth2.resourceserver.jwt.issuer-uri", matchIfMissing = true)
        SecurityFilterChain failClosedSecurity(HttpSecurity http) throws Exception {
                AuthenticationEntryPoint unauthorized = (request, response, exception) -> response.sendError(401);
                return http
                                .csrf(AbstractHttpConfigurer::disable)
                                .authorizeHttpRequests(auth -> auth
                                                .requestMatchers(HttpMethod.GET, "/actuator/health",
                                                                "/actuator/health/**")
                                                .permitAll()
                                                .anyRequest().authenticated())
                                .exceptionHandling(ex -> ex.authenticationEntryPoint(unauthorized))
                                .build();
        }
}
