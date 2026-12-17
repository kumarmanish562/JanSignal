package com.nobitech.jansignal.reconciliation.api;

import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.api.ApiValidationLimits;
import com.nobitech.jansignal.common.api.PageResponse;
import com.nobitech.jansignal.reconciliation.api.dto.ReconciliationResponse;
import com.nobitech.jansignal.reconciliation.api.dto.ResolveConflictRequest;
import com.nobitech.jansignal.reconciliation.application.ReconciliationDecisionService;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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

    public ReconciliationController(
            ReconciliationDecisionService decisionService,
            AuthenticatedActorResolver actorResolver) {
        this.decisionService = decisionService;
        this.actorResolver = actorResolver;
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
