package com.nobitech.jansignal.reconciliation.engine;

import com.nobitech.jansignal.reconciliation.domain.ContradictionDetectionResult;
import com.nobitech.jansignal.reconciliation.domain.ContradictionDetectionStatus;
import com.nobitech.jansignal.reconciliation.domain.CorrectionEvidence;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationAction;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationOutcome;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationReasonCode;
import com.nobitech.jansignal.reconciliation.domain.TemporalEvidence;
import com.nobitech.jansignal.reconciliation.domain.TemporalReasoningResult;
import com.nobitech.jansignal.reconciliation.domain.TemporalRelation;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class CorrectionDetectionEngine {

    private final TemporalReasoningEngine temporalEngine;

    public CorrectionDetectionEngine() {
        this(new TemporalReasoningEngine());
    }

    public CorrectionDetectionEngine(TemporalReasoningEngine temporalEngine) {
        this.temporalEngine = temporalEngine;
    }

    public TemporalReasoningResult evaluate(
            ReconciliationCandidate incoming,
            TemporalEvidence incomingEvidence,
            ContradictionDetectionResult contradictions,
            TemporalEvidence referenceEvidence,
            CorrectionEvidence correctionEvidence) {
        Objects.requireNonNull(incoming, "incoming must not be null");
        Objects.requireNonNull(incomingEvidence, "incomingEvidence must not be null");
        Objects.requireNonNull(contradictions, "contradictions must not be null");

        if (contradictions.status() == ContradictionDetectionStatus.CONTRADICTION_FOUND) {
            ReconciliationCandidate ref = contradictions.authoritativeConflicts().isEmpty()
                    ? contradictions.conflictingCandidates().get(0)
                    : contradictions.authoritativeConflicts().get(0);
            TemporalEvidence refEv = referenceEvidence != null
                    ? referenceEvidence
                    : TemporalEvidence.fromCandidate(ref, false);

            TemporalRelation relation = temporalEngine.compareSourceOrder(incoming, incomingEvidence, ref, refEv);
            List<ReconciliationReasonCode> reasons = new ArrayList<>(contradictions.reasons());

            if (relation == TemporalRelation.BEFORE) {
                reasons.add(ReconciliationReasonCode.OLDER_SOURCE_EVENT);
                return new TemporalReasoningResult(
                        relation, ReconciliationOutcome.STALE_INFORMATION, ref,
                        reasons, true, ReconciliationAction.REVIEW_STALE_INFORMATION);
            }

            if (correctionEvidence != null
                    && (correctionEvidence.explicitCorrectionIndicator() || correctionEvidence.sameAggregateUpdate())) {
                reasons.add(ReconciliationReasonCode.EXPLICIT_CORRECTION_INDICATOR);
                return new TemporalReasoningResult(
                        relation, ReconciliationOutcome.CORRECTION_CANDIDATE, ref,
                        reasons, true, ReconciliationAction.REVIEW_CORRECTION);
            }

            return new TemporalReasoningResult(
                    relation, ReconciliationOutcome.CONTRADICTION, ref,
                    reasons, true, ReconciliationAction.REVIEW_CONFLICT);
        }

        if (contradictions.status() == ContradictionDetectionStatus.COMPATIBLE_INFORMATION) {
            return new TemporalReasoningResult(
                    TemporalRelation.UNKNOWN, ReconciliationOutcome.COMPATIBLE_UPDATE, null,
                    contradictions.reasons(), false, ReconciliationAction.CONTINUE_NORMAL_WORKFLOW);
        }

        if (contradictions.status() == ContradictionDetectionStatus.INCONCLUSIVE) {
            return new TemporalReasoningResult(
                    TemporalRelation.UNKNOWN, ReconciliationOutcome.AMBIGUOUS, null,
                    contradictions.reasons(), true, ReconciliationAction.REQUEST_CLARIFICATION);
        }

        return new TemporalReasoningResult(
                TemporalRelation.UNKNOWN, ReconciliationOutcome.NEW_ANNOUNCEMENT, null,
                contradictions.reasons(), false, ReconciliationAction.CONTINUE_NORMAL_WORKFLOW);
    }
}
