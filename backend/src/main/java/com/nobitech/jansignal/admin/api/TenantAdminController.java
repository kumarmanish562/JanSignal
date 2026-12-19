package com.nobitech.jansignal.admin.api;

import com.nobitech.jansignal.admin.api.dto.CreateVenueRequest;
import com.nobitech.jansignal.admin.api.dto.OperatorAdminResponse;
import com.nobitech.jansignal.admin.api.dto.TenantSummaryResponse;
import com.nobitech.jansignal.admin.api.dto.UpdateTenantRequest;
import com.nobitech.jansignal.admin.api.dto.UpdateVenueRequest;
import com.nobitech.jansignal.admin.api.dto.UpsertOperatorRequest;
import com.nobitech.jansignal.admin.api.dto.VenueAdminResponse;
import com.nobitech.jansignal.admin.application.TenantAdministrationService;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Validated
@RequestMapping("/api/v1/admin/tenants/{tenantId}")
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class TenantAdminController {

    private final TenantAdministrationService administrationService;
    private final AuthenticatedActorResolver actorResolver;

    public TenantAdminController(
            TenantAdministrationService administrationService,
            AuthenticatedActorResolver actorResolver) {
        this.administrationService = administrationService;
        this.actorResolver = actorResolver;
    }

    @GetMapping
    public ResponseEntity<TenantSummaryResponse> getTenant(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok(TenantSummaryResponse.from(administrationService.getTenant(actor, tenantId)));
    }

    @PatchMapping
    public ResponseEntity<TenantSummaryResponse> updateTenant(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @Valid @RequestBody UpdateTenantRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok(TenantSummaryResponse.from(
                administrationService.updateTenant(actor, tenantId, request)));
    }

    @GetMapping("/venues")
    public ResponseEntity<List<VenueAdminResponse>> listVenues(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok(administrationService.listVenues(actor, tenantId).stream()
                .map(VenueAdminResponse::from)
                .toList());
    }

    @PostMapping("/venues")
    public ResponseEntity<VenueAdminResponse> createVenue(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @Valid @RequestBody CreateVenueRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        VenueAdminResponse created = VenueAdminResponse.from(
                administrationService.createVenue(actor, tenantId, request));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/venues/{venueId}")
    public ResponseEntity<VenueAdminResponse> updateVenue(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @Valid @RequestBody UpdateVenueRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok(VenueAdminResponse.from(
                administrationService.updateVenue(actor, tenantId, venueId, request)));
    }

    @GetMapping("/operators")
    public ResponseEntity<List<OperatorAdminResponse>> listOperators(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok(administrationService.listOperators(actor, tenantId).stream()
                .map(OperatorAdminResponse::from)
                .toList());
    }

    @PostMapping("/operators")
    public ResponseEntity<OperatorAdminResponse> upsertOperator(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @Valid @RequestBody UpsertOperatorRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok(OperatorAdminResponse.from(
                administrationService.upsertOperator(actor, tenantId, request)));
    }
}
