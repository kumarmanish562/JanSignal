package com.nobitech.jansignal.auth.api;

import com.nobitech.jansignal.auth.domain.ActorIdentity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class AuthenticatedActorResolver {

    public ActorIdentity resolve(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new AuthenticationCredentialsNotFoundException("Authenticated operator is required");
        }
        if (authentication.getPrincipal() instanceof Jwt jwt) {
            String issuer = jwt.getIssuer() != null ? jwt.getIssuer().toString() : null;
            return new ActorIdentity(issuer, jwt.getSubject());
        }
        return new ActorIdentity("spring-security-test", authentication.getName());
    }
}
