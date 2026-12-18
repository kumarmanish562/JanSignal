package com.nobitech.jansignal.auth.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.util.ArrayList;
import java.util.List;

@Configuration
@ConditionalOnProperty(prefix = "jansignal.security.cognito", name = "enabled", havingValue = "true")
public class CognitoJwtConfig {

    @Bean
    public JwtDecoder cognitoJwtDecoder(CognitoSecurityProperties props) {
        if (props.getIssuerUri() == null || props.getIssuerUri().isBlank()) {
            throw new IllegalStateException("jansignal.security.cognito.issuer-uri must be configured when Cognito is enabled");
        }
        if (props.getClientId() == null || props.getClientId().isBlank()) {
            throw new IllegalStateException("jansignal.security.cognito.client-id must be configured when Cognito is enabled");
        }
        String jwksUri = (props.getJwksUri() != null && !props.getJwksUri().isBlank())
                ? props.getJwksUri()
                : props.getIssuerUri() + "/.well-known/jwks.json";

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwksUri)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(buildValidator(props));
        return decoder;
    }

    public static OAuth2TokenValidator<Jwt> buildValidator(CognitoSecurityProperties props) {
        List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
        validators.add(JwtValidators.createDefaultWithIssuer(props.getIssuerUri()));
        validators.add(jwt -> {
            if (jwt.getExpiresAt() == null) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Missing required exp claim", null));
            }
            if (jwt.getSubject() == null || jwt.getSubject().isBlank()) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Missing required sub claim", null));
            }
            String tokenUse = jwt.getClaimAsString("token_use");
            if (!"access".equals(tokenUse)) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Only Cognito access tokens are accepted", null));
            }
            if (props.getClientId() != null && !props.getClientId().isBlank()) {
                String clientId = jwt.getClaimAsString("client_id");
                if (!props.getClientId().equals(clientId)) {
                    return OAuth2TokenValidatorResult.failure(
                            new OAuth2Error("invalid_token", "Token client_id does not match", null));
                }
            }
            return OAuth2TokenValidatorResult.success();
        });
        return new DelegatingOAuth2TokenValidator<>(validators);
    }
}
