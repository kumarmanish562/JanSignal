package com.nobitech.jansignal.auth.api;

import com.nobitech.jansignal.auth.api.dto.AccessibleTenantResponse;
import com.nobitech.jansignal.auth.api.dto.AccessibleVenueResponse;
import com.nobitech.jansignal.auth.api.dto.AuthenticatedOperatorResponse;
import com.nobitech.jansignal.auth.api.dto.EffectivePermissionsResponse;
import com.nobitech.jansignal.auth.api.dto.OperatorMembershipResponse;
import com.nobitech.jansignal.auth.application.AuthApplicationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
@Validated
@ConditionalOnBean(AuthApplicationService.class)
@Tag(name = "Authentication & Workspace Discovery", description = "Authenticated operator profile, memberships, accessible tenants/venues, and effective permissions")
@SecurityRequirement(name = "bearerAuth")
public class AuthController {

    private final AuthenticatedActorResolver actorResolver;
    private final AuthApplicationService authApplicationService;

    public AuthController(
            AuthenticatedActorResolver actorResolver,
            AuthApplicationService authApplicationService) {
        this.actorResolver = actorResolver;
        this.authApplicationService = authApplicationService;
    }

    @GetMapping("/me")
    @Operation(summary = "Retrieve authenticated operator identity", description = "Returns minimal operator identity and whether an active JanSignal membership exists.")
    @ApiResponse(responseCode = "200", description = "Authenticated operator profile returned")
    @ApiResponse(responseCode = "401", description = "Missing or invalid Cognito access token")
    public ResponseEntity<AuthenticatedOperatorResponse> me(Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        String displayName = null;
        String email = null;
        if (authentication.getPrincipal() instanceof Jwt jwt) {
            displayName = jwt.getClaimAsString("name");
            if (displayName == null) {
                displayName = jwt.getClaimAsString("preferred_username");
            }
            email = jwt.getClaimAsString("email");
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(authApplicationService.getAuthenticatedOperator(actor, displayName, email));
    }

    @GetMapping("/memberships")
    @Operation(summary = "Retrieve operator's active memberships", description = "Discovers memberships via GSI2 and revalidates each against authoritative base-table records.")
    @ApiResponse(responseCode = "200", description = "Active memberships returned")
    @ApiResponse(responseCode = "401", description = "Missing or invalid Cognito access token")
    public ResponseEntity<List<OperatorMembershipResponse>> memberships(Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(authApplicationService.listActiveMemberships(actor));
    }

    @GetMapping("/tenants")
    @Operation(summary = "Retrieve accessible tenants", description = "Returns active tenants associated with the operator's active memberships.")
    @ApiResponse(responseCode = "200", description = "Accessible tenants returned")
    @ApiResponse(responseCode = "401", description = "Missing or invalid Cognito access token")
    public ResponseEntity<List<AccessibleTenantResponse>> tenants(Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(authApplicationService.listAccessibleTenants(actor));
    }

    @GetMapping("/tenants/{tenantId}/venues")
    @Operation(summary = "Retrieve authorized venues", description = "Returns active venues explicitly assigned to the operator's active membership in the requested tenant.")
    @ApiResponse(responseCode = "200", description = "Authorized venues returned")
    @ApiResponse(responseCode = "401", description = "Missing or invalid Cognito access token")
    @ApiResponse(responseCode = "403", description = "Operator lacks active membership in the requested tenant")
    public ResponseEntity<List<AccessibleVenueResponse>> venues(
            Authentication authentication,
            @PathVariable @NotBlank @Size(max = 36) String tenantId) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(authApplicationService.listAccessibleVenues(actor, tenantId));
    }

    @GetMapping("/tenants/{tenantId}/venues/{venueId}/permissions")
    @Operation(summary = "Retrieve effective venue permissions", description = "Returns effective roles and UI-presentation permissions for the operator in the selected venue.")
    @ApiResponse(responseCode = "200", description = "Effective permissions returned")
    @ApiResponse(responseCode = "401", description = "Missing or invalid Cognito access token")
    @ApiResponse(responseCode = "403", description = "Operator is not authorized for the requested tenant or venue")
    public ResponseEntity<EffectivePermissionsResponse> permissions(
            Authentication authentication,
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(authApplicationService.getEffectivePermissions(actor, tenantId, venueId));
    }
}
