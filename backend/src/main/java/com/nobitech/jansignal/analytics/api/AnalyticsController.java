package com.nobitech.jansignal.analytics.api;

import com.nobitech.jansignal.analytics.api.dto.VenueAnalyticsResponse;
import com.nobitech.jansignal.analytics.application.AnalyticsService;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/analytics")
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final AuthenticatedActorResolver actorResolver;

    public AnalyticsController(
            AnalyticsService analyticsService,
            AuthenticatedActorResolver actorResolver) {
        this.analyticsService = analyticsService;
        this.actorResolver = actorResolver;
    }

    @GetMapping
    public ResponseEntity<VenueAnalyticsResponse> getVenueAnalytics(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok(analyticsService.getVenueAnalytics(actor, tenantId, venueId));
    }
}
