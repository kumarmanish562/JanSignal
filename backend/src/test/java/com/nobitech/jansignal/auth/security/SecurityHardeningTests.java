package com.nobitech.jansignal.auth.security;

import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.application.OperatorPermission;
import com.nobitech.jansignal.auth.application.OperatorPermissionPolicy;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityHardeningTests {

    private final AuthenticatedActorResolver actorResolver = new AuthenticatedActorResolver();

    @Test
    void actorResolverRejectsNullUnauthenticatedAndAnonymousPrincipals() {
        assertThatThrownBy(() -> actorResolver.resolve(null))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);

        TestingAuthenticationToken unauthenticated = new TestingAuthenticationToken("user", "creds");
        unauthenticated.setAuthenticated(false);
        assertThatThrownBy(() -> actorResolver.resolve(unauthenticated))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);

        AnonymousAuthenticationToken anonymous = new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
        assertThatThrownBy(() -> actorResolver.resolve(anonymous))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
    }

    @Test
    void actorResolverMapsJwtPrincipalToExactIssuerAndSubject() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .issuer("https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_TestPool")
                .subject("sub-12345")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        ActorIdentity identity = actorResolver.resolve(
                new JwtAuthenticationToken(jwt, AuthorityUtils.NO_AUTHORITIES));

        assertThat(identity.issuer()).isEqualTo("https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_TestPool");
        assertThat(identity.subject()).isEqualTo("sub-12345");
    }

    @Test
    void verifierCannotPerformOperatorOnlyMutationsWithoutOperatorRole() {
        Set<OperatorPermission> permissions = OperatorPermissionPolicy.effectivePermissions(Set.of("VERIFIER"));

        assertThat(permissions).doesNotContain(
                OperatorPermission.CREATE_ANNOUNCEMENT,
                OperatorPermission.EDIT_ANNOUNCEMENT,
                OperatorPermission.SUBMIT_ANNOUNCEMENT,
                OperatorPermission.CREATE_CORRECTION,
                OperatorPermission.WITHDRAW_DRAFT);
    }

    @Test
    void unknownOrArbitraryRoleNamesGrantZeroPermissions() {
        assertThat(OperatorPermissionPolicy.effectivePermissions(Set.of("SUPER_ADMIN", "ROOT", "ADMIN"))).isEmpty();
    }
}
