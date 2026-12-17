package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.persistence.AnnouncementTransactionRepository;
import com.nobitech.jansignal.auth.application.AuthorizedContext;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.common.persistence.FingerprintUtils;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class ReconciliationDecisionService {

    private final VenueAuthorizationService authorizationService;
    private final ReconciliationRepository reconciliationRepository;
    private final AnnouncementTransactionRepository transactionRepository;
    private final Clock clock;

    @Autowired
    public ReconciliationDecisionService(
            VenueAuthorizationService authorizationService,
            ReconciliationRepository reconciliationRepository,
            AnnouncementTransactionRepository transactionRepository) {
        this(authorizationService, reconciliationRepository, transactionRepository, Clock.systemUTC());
    }

    public ReconciliationDecisionService(
            VenueAuthorizationService authorizationService,
            ReconciliationRepository reconciliationRepository,
            AnnouncementTransactionRepository transactionRepository,
            Clock clock) {
        this.authorizationService = authorizationService;
        this.reconciliationRepository = reconciliationRepository;
        this.transactionRepository = transactionRepository;
        this.clock = clock;
    }

    public List<ReconciliationRecordItem> listPendingConflicts(ActorIdentity actor, String tenantId, String venueId, int limit) {
        AuthorizedContext ctx = authorizationService.authorize(actor, tenantId, venueId, "VERIFIER");
        PagedResult<ReconciliationRecordItem> page = reconciliationRepository.listConflictQueue(ctx.tenantId(), ctx.venueId(), limit, null);
        return page.items().stream()
                .map(c -> {
                    String reconId = c.getReconciliationId() != null ? c.getReconciliationId()
                            : (c.getSk() != null && c.getSk().startsWith("RECON#") ? c.getSk().substring(6) : null);
                    return reconciliationRepository.findById(ctx.tenantId(), ctx.venueId(), reconId);
                })
                .flatMap(Optional::stream)
                .filter(r -> "PENDING".equals(r.getStatus()))
                .toList();
    }

    public ReconciliationRecordItem getConflict(ActorIdentity actor, String tenantId, String venueId, String reconId) {
        AuthorizedContext ctx = authorizationService.authorize(actor, tenantId, venueId, "VERIFIER");
        return reconciliationRepository.findById(ctx.tenantId(), ctx.venueId(), reconId)
                .orElseThrow(() -> new ResourceNotFoundException("Reconciliation record not found"));
    }

    public void resolveConflict(
            ActorIdentity actor, String tenantId, String venueId, String reconId,
            String resolutionType, String selectedAnnouncementId, int selectedVersion,
            long expectedPublicationRevision, String idempotencyKey) {
        AuthorizedContext ctx = authorizationService.authorize(actor, tenantId, venueId, "VERIFIER");
        ReconciliationRecordItem rec = reconciliationRepository.findById(ctx.tenantId(), ctx.venueId(), reconId)
                .orElseThrow(() -> new ResourceNotFoundException("Reconciliation record not found"));
        if (!"PENDING".equals(rec.getStatus())) {
            throw new BusinessConflictException("Reconciliation record is not PENDING");
        }
        Instant now = clock.instant();
        String reqHash = FingerprintUtils.requestFingerprint("RESOLVE_CONFLICT", ctx.tenantId(), ctx.venueId(),
                reconId, resolutionType, selectedAnnouncementId, String.valueOf(selectedVersion),
                String.valueOf(expectedPublicationRevision));
        var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(), ctx.membershipRevision(), "VERIFIER");
        transactionRepository.resolveConflict(
                ctx.tenantId(), ctx.venueId(), reconId, resolutionType, selectedAnnouncementId, selectedVersion,
                expectedPublicationRevision, txActor, idempotencyKey, reqHash, now);
    }
}
