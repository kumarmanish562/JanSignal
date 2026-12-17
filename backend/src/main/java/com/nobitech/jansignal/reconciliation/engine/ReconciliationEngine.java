package com.nobitech.jansignal.reconciliation.engine;

import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryResult;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryStatus;
import com.nobitech.jansignal.reconciliation.domain.ContradictionDetectionResult;
import com.nobitech.jansignal.reconciliation.domain.ContradictionDetectionStatus;
import com.nobitech.jansignal.reconciliation.domain.CorrectionEvidence;
import com.nobitech.jansignal.reconciliation.domain.DuplicateDetectionResult;
import com.nobitech.jansignal.reconciliation.domain.DuplicateDetectionStatus;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationAction;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationOutcome;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationReasonCode;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationResult;
import com.nobitech.jansignal.reconciliation.domain.TemporalEvidence;
import com.nobitech.jansignal.reconciliation.domain.TemporalReasoningResult;
import com.nobitech.jansignal.venue.domain.DomainType;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class ReconciliationEngine {

    private final DuplicateDetectionEngine duplicateEngine;
    private final ContradictionDetectionEngine contradictionEngine;
    private final CorrectionDetectionEngine correctionEngine;

    public ReconciliationEngine() {
        this(new DuplicateDetectionEngine(), new ContradictionDetectionEngine(), new CorrectionDetectionEngine());
    }

    public ReconciliationEngine(
            DuplicateDetectionEngine duplicateEngine,
            ContradictionDetectionEngine contradictionEngine,
            CorrectionDetectionEngine correctionEngine) {
        this.duplicateEngine = duplicateEngine;
        this.contradictionEngine = contradictionEngine;
        this.correctionEngine = correctionEngine;
    }

    public ReconciliationResult reconcile(
            ReconciliationCandidate incoming,
            CandidateDiscoveryResult discovery,
            DomainType domainType,
            String customDomainKey,
            TemporalEvidence incomingTemporal,
            CorrectionEvidence correctionEvidence,
            Instant analyzedAt) {
        Objects.requireNonNull(incoming, "incoming must not be null");
        Objects.requireNonNull(discovery, "discovery must not be null");
        Objects.requireNonNull(domainType, "domainType must not be null");
        Objects.requireNonNull(analyzedAt, "analyzedAt must not be null");

        if (discovery.status() == CandidateDiscoveryStatus.INCONSISTENT_OWNERSHIP) {
            return new ReconciliationResult(
                    ReconciliationOutcome.AMBIGUOUS, incoming, discovery.candidates(),
                    List.of(ReconciliationReasonCode.INSUFFICIENT_EVIDENCE), List.of(),
                    ReconciliationAction.REQUEST_CLARIFICATION, true, analyzedAt);
        }

        DuplicateDetectionResult dup = duplicateEngine.detect(incoming, discovery, domainType, customDomainKey);
        ContradictionDetectionResult contra = contradictionEngine.detect(incoming, discovery, domainType, customDomainKey);

        // Priority 1: Authoritative contradiction (stale / correction / unresolved) takes precedence over duplicates
        if (contra.status() == ContradictionDetectionStatus.CONTRADICTION_FOUND) {
            TemporalEvidence inEv = incomingTemporal != null
                    ? incomingTemporal
                    : TemporalEvidence.fromCandidate(incoming, false);
            TemporalReasoningResult tr = correctionEngine.evaluate(
                    incoming, inEv, contra, null, correctionEvidence);
            return new ReconciliationResult(
                    tr.outcome(), incoming, contra.conflictingCandidates(),
                    tr.reasons(), contra.differences(),
                    tr.recommendedAction(), true, analyzedAt);
        }

        // Priority 2: Ambiguous / incomplete evidence
        if (contra.status() == ContradictionDetectionStatus.INCONCLUSIVE
                || dup.status() == DuplicateDetectionStatus.INCONCLUSIVE) {
            return new ReconciliationResult(
                    ReconciliationOutcome.AMBIGUOUS, incoming, discovery.candidates(),
                    List.of(ReconciliationReasonCode.INSUFFICIENT_EVIDENCE), List.of(),
                    ReconciliationAction.REQUEST_CLARIFICATION, true, analyzedAt);
        }

        // Priority 3: Exact or semantic duplicate
        if (dup.status() == DuplicateDetectionStatus.EXACT_MATCH
                || dup.status() == DuplicateDetectionStatus.STRUCTURED_EQUIVALENCE_MATCH) {
            return new ReconciliationResult(
                    dup.outcome(), incoming, dup.matchingCandidates(),
                    dup.reasons(), List.of(),
                    dup.recommendedAction(), dup.requiresHumanReview(), analyzedAt);
        }

        // Priority 4: Compatible update
        if (contra.status() == ContradictionDetectionStatus.COMPATIBLE_INFORMATION) {
            return new ReconciliationResult(
                    ReconciliationOutcome.COMPATIBLE_UPDATE, incoming, discovery.candidates(),
                    contra.reasons(), List.of(),
                    ReconciliationAction.CONTINUE_NORMAL_WORKFLOW, false, analyzedAt);
        }

        // Priority 5: New announcement
        return new ReconciliationResult(
                ReconciliationOutcome.NEW_ANNOUNCEMENT, incoming, List.of(),
                List.of(ReconciliationReasonCode.NO_RELEVANT_CANDIDATE), List.of(),
                ReconciliationAction.CONTINUE_NORMAL_WORKFLOW, false, analyzedAt);
    }
}
