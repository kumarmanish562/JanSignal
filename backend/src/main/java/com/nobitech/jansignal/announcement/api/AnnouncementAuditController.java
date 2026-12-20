package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.audit.persistence.AuditEventItem;
import com.nobitech.jansignal.audit.persistence.AuditEventRepository;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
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

import java.time.Instant;
import java.util.List;

@RestController
@Validated
@RequestMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}")
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementAuditController {

    private final AuditEventRepository auditEventRepository;
    private final VenueAuthorizationService authorizationService;
    private final AuthenticatedActorResolver actorResolver;

    public AnnouncementAuditController(
            AuditEventRepository auditEventRepository,
            VenueAuthorizationService authorizationService,
            AuthenticatedActorResolver actorResolver) {
        this.auditEventRepository = auditEventRepository;
        this.authorizationService = authorizationService;
        this.actorResolver = actorResolver;
    }

    @GetMapping("/announcements/{announcementId}/audit")
    public ResponseEntity<List<AuditEventSummaryResponse>> listAnnouncementAudit(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        authorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        List<AuditEventSummaryResponse> events = auditEventRepository
                .listByAnnouncement(tenantId, venueId, announcementId, true, 50, null)
                .items()
                .stream()
                .map(AuditEventSummaryResponse::from)
                .toList();
        return ResponseEntity.ok(events);
    }

    @GetMapping("/audit")
    public ResponseEntity<List<AuditEventSummaryResponse>> listVenueAudit(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        authorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        List<AuditEventSummaryResponse> events = auditEventRepository
                .listByVenue(tenantId, venueId, false, 50, null)
                .items()
                .stream()
                .map(AuditEventSummaryResponse::from)
                .toList();
        return ResponseEntity.ok(events);
    }

    public record AuditEventSummaryResponse(
            String eventId,
            String announcementId,
            String eventType,
            String actorSubject,
            String actorRole,
            String details,
            Instant createdAt) {

        static AuditEventSummaryResponse from(AuditEventItem item) {
            return new AuditEventSummaryResponse(
                    item.getEventId(),
                    item.getAnnouncementId(),
                    item.getAction(),
                    item.getActorId(),
                    item.getVersionNumber() == null ? "OPERATOR" : "v" + item.getVersionNumber(),
                    item.getReason(),
                    item.getTimestamp());
        }
    }
}
