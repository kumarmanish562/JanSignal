package com.nobitech.jansignal.reconciliation.api;

import com.nobitech.jansignal.announcement.api.AnnouncementApiMapper;
import com.nobitech.jansignal.announcement.api.dto.response.PublicAnnouncementResponse;
import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.api.ApiValidationLimits;
import com.nobitech.jansignal.common.api.PageResponse;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.api.dto.ReconciliationComparisonResponse;
import com.nobitech.jansignal.reconciliation.api.dto.ReconciliationResponse;
import com.nobitech.jansignal.reconciliation.api.dto.ResolveConflictRequest;
import com.nobitech.jansignal.reconciliation.application.OperationalComparisonService;
import com.nobitech.jansignal.reconciliation.application.ReconciliationDecisionService;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Validated
@RequestMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/reconciliation")
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class ReconciliationController {

    private final ReconciliationDecisionService decisionService;
    private final AuthenticatedActorResolver actorResolver;
    private final AnnouncementApplicationService announcementService;
    private final CurrentPublicationRepository currentPublicationRepository;

    @Autowired
    public ReconciliationController(
            ReconciliationDecisionService decisionService,
            AuthenticatedActorResolver actorResolver,
            ObjectProvider<AnnouncementApplicationService> announcementServiceProvider,
            ObjectProvider<CurrentPublicationRepository> currentPublicationRepositoryProvider) {
        this(
                decisionService,
                actorResolver,
                announcementServiceProvider.getIfAvailable(),
                currentPublicationRepositoryProvider.getIfAvailable());
    }

    public ReconciliationController(
            ReconciliationDecisionService decisionService,
            AuthenticatedActorResolver actorResolver) {
        this.decisionService = decisionService;
        this.actorResolver = actorResolver;
        this.announcementService = null;
        this.currentPublicationRepository = null;
    }

    public ReconciliationController(
            ReconciliationDecisionService decisionService,
            AuthenticatedActorResolver actorResolver,
            AnnouncementApplicationService announcementService,
            CurrentPublicationRepository currentPublicationRepository) {
        this.decisionService = decisionService;
        this.actorResolver = actorResolver;
        this.announcementService = announcementService;
        this.currentPublicationRepository = currentPublicationRepository;
    }

    @GetMapping("/conflicts")
    public ResponseEntity<PageResponse<ReconciliationResponse>> listConflicts(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(ApiValidationLimits.MAX_PAGE_SIZE) int limit,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        List<ReconciliationResponse> items = decisionService.listPendingConflicts(actor, tenantId, venueId, limit)
                .stream().map(this::toResponse).toList();
        return ResponseEntity.ok(new PageResponse<>(items, null));
    }

    @GetMapping("/conflicts/{reconciliationId}")
    public ResponseEntity<ReconciliationResponse> getConflict(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String reconciliationId,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return ResponseEntity.ok(toResponse(decisionService.getConflict(actor, tenantId, venueId, reconciliationId)));
    }

    @GetMapping("/conflicts/{reconciliationId}/comparison")
    public ResponseEntity<ReconciliationComparisonResponse> getConflictComparison(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String reconciliationId,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        ReconciliationRecordItem rec = decisionService.getConflict(actor, tenantId, venueId, reconciliationId);

        Announcement candidateAggregate = null;
        AnnouncementVersion candidate = null;
        if (announcementService != null && rec.getSelectedAnnouncementId() != null && rec.getSelectedVersion() != null) {
            candidateAggregate = announcementService.getAnnouncement(
                    actor, tenantId, venueId, rec.getSelectedAnnouncementId());
            candidate = announcementService.getVersion(
                    actor, tenantId, venueId, rec.getSelectedAnnouncementId(), rec.getSelectedVersion());
        }

        CurrentPublicationItem current = null;
        if (currentPublicationRepository != null && rec.getCandidateAnnouncementIds() != null) {
            for (String cid : rec.getCandidateAnnouncementIds()) {
                var pubOpt = currentPublicationRepository.findCurrent(tenantId, venueId, cid);
                if (pubOpt.isPresent()) {
                    current = pubOpt.get();
                    break;
                }
            }
        }

        var diffs = OperationalComparisonService.compare(current, candidateAggregate, candidate);
        PublicAnnouncementResponse currentDto = current == null ? null : new PublicAnnouncementResponse(
                current.getAnnouncementId(),
                current.getCategory() == null ? AnnouncementCategory.GENERAL : AnnouncementCategory.valueOf(current.getCategory()),
                current.getTitle(),
                current.getMessage(),
                current.getLocation(),
                current.getScheduledTime(),
                current.getRequiredAction(),
                current.getPriority() == null ? AnnouncementPriority.NORMAL : AnnouncementPriority.valueOf(current.getPriority()),
                "en",
                current.getPublishedVersionNumber() == null ? 1 : current.getPublishedVersionNumber(),
                current.getPublicationRevision() == null ? 1L : current.getPublicationRevision(),
                current.getDomainAttributes() == null ? java.util.Map.of() : current.getDomainAttributes(),
                current.getPublishedAt(),
                current.getExpiresAt());
        return ResponseEntity.ok(new ReconciliationComparisonResponse(
                rec.getReconciliationId(),
                rec.getStatus(),
                rec.getMatchOutcome(),
                rec.getExpectedPublicationRevision(),
                currentDto,
                candidate == null ? null : AnnouncementApiMapper.toResponse(candidate),
                diffs));
    }

    @PostMapping("/conflicts/{reconciliationId}/resolve")
    public ResponseEntity<Void> resolveConflict(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String reconciliationId,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody ResolveConflictRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        decisionService.resolveConflict(actor, tenantId, venueId, reconciliationId,
                request.resolutionType(), request.selectedAnnouncementId(),
                request.selectedVersion(), request.expectedPublicationRevision(), idempotencyKey);
        return ResponseEntity.ok().build();
    }

    private ReconciliationResponse toResponse(ReconciliationRecordItem item) {
        return new ReconciliationResponse(
                item.getReconciliationId(), item.getStatus(), item.getMatchOutcome(),
                item.getResolutionType(), item.getSelectedAnnouncementId(),
                item.getSelectedVersion(), item.getExpectedPublicationRevision(),
                item.getCandidateAnnouncementIds(), item.getCreatedAt(), item.getResolvedAt());
    }
}
