package com.nobitech.jansignal.reconciliation.engine;

import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.reconciliation.comparison.StructuredFactComparator;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryResult;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryStatus;
import com.nobitech.jansignal.reconciliation.domain.DuplicateDetectionResult;
import com.nobitech.jansignal.reconciliation.domain.DuplicateDetectionStatus;
import com.nobitech.jansignal.reconciliation.domain.FactEquivalenceResult;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationAction;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationOutcome;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationReasonCode;
import com.nobitech.jansignal.venue.domain.DomainType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class DuplicateDetectionEngine {

    private final StructuredFactComparator comparator;

    public DuplicateDetectionEngine() {
        this(new StructuredFactComparator());
    }

    public DuplicateDetectionEngine(StructuredFactComparator comparator) {
        this.comparator = comparator;
    }

    public DuplicateDetectionResult detect(
            ReconciliationCandidate incoming,
            CandidateDiscoveryResult discovery,
            DomainType domainType,
            String customDomainKey) {
        Objects.requireNonNull(incoming, "incoming must not be null");
        Objects.requireNonNull(discovery, "discovery must not be null");
        Objects.requireNonNull(domainType, "domainType must not be null");

        boolean incomplete = discovery.queryLimitsReached()
                || discovery.status() == CandidateDiscoveryStatus.BOUNDED_INCOMPLETE
                || discovery.status() == CandidateDiscoveryStatus.INSUFFICIENT_SUBJECT_IDENTITY
                || discovery.status() == CandidateDiscoveryStatus.INCONSISTENT_OWNERSHIP;

        List<ReconciliationCandidate> exactMatches = new ArrayList<>();
        List<ReconciliationCandidate> semanticMatches = new ArrayList<>();
        boolean sawInsufficientEvidence = false;

        for (ReconciliationCandidate existing : discovery.candidates()) {
            if (isSelf(incoming, existing)) {
                continue;
            }
            if (!incoming.tenantId().equals(existing.tenantId())
                    || !incoming.venueId().equals(existing.venueId())) {
                continue;
            }
            FactEquivalenceResult eq = comparator.compare(incoming, existing, domainType, customDomainKey);
            if (eq.exactContentMatch() && eq.outcome() == FactEquivalenceResult.Outcome.EQUIVALENT) {
                exactMatches.add(existing);
            } else if (eq.outcome() == FactEquivalenceResult.Outcome.EQUIVALENT) {
                semanticMatches.add(existing);
            } else if (eq.outcome() == FactEquivalenceResult.Outcome.INSUFFICIENT_EVIDENCE) {
                sawInsufficientEvidence = true;
            }
        }

        if (!exactMatches.isEmpty()) {
            ReconciliationCandidate auth = firstAuthoritative(exactMatches);
            Set<ReconciliationReasonCode> reasons = new LinkedHashSet<>();
            reasons.add(ReconciliationReasonCode.SAME_SUBJECT_OCCURRENCE);
            reasons.add(ReconciliationReasonCode.EXACT_CONTENT_MATCH);
            if (exactMatches.size() > 1) {
                reasons.add(ReconciliationReasonCode.MULTIPLE_PLAUSIBLE_CANDIDATES);
            }
            return new DuplicateDetectionResult(
                    DuplicateDetectionStatus.EXACT_MATCH,
                    ReconciliationOutcome.EXACT_DUPLICATE,
                    exactMatches,
                    auth,
                    List.copyOf(reasons),
                    incomplete,
                    false,
                    ReconciliationAction.FLAG_POSSIBLE_DUPLICATE);
        }

        if (!semanticMatches.isEmpty()) {
            ReconciliationCandidate auth = firstAuthoritative(semanticMatches);
            Set<ReconciliationReasonCode> reasons = new LinkedHashSet<>();
            reasons.add(ReconciliationReasonCode.SAME_SUBJECT_OCCURRENCE);
            reasons.add(ReconciliationReasonCode.EQUIVALENT_STRUCTURED_FACTS);
            if (semanticMatches.size() > 1) {
                reasons.add(ReconciliationReasonCode.MULTIPLE_PLAUSIBLE_CANDIDATES);
            }
            return new DuplicateDetectionResult(
                    DuplicateDetectionStatus.STRUCTURED_EQUIVALENCE_MATCH,
                    ReconciliationOutcome.SEMANTIC_DUPLICATE,
                    semanticMatches,
                    auth,
                    List.copyOf(reasons),
                    incomplete,
                    false,
                    ReconciliationAction.FLAG_POSSIBLE_DUPLICATE);
        }

        if (sawInsufficientEvidence || incomplete) {
            return new DuplicateDetectionResult(
                    DuplicateDetectionStatus.INCONCLUSIVE,
                    null,
                    List.of(),
                    null,
                    List.of(ReconciliationReasonCode.INSUFFICIENT_EVIDENCE),
                    incomplete,
                    true,
                    ReconciliationAction.REQUEST_CLARIFICATION);
        }

        return new DuplicateDetectionResult(
                DuplicateDetectionStatus.NO_DUPLICATE_MATCH,
                null,
                List.of(),
                null,
                List.of(ReconciliationReasonCode.NO_RELEVANT_CANDIDATE),
                false,
                false,
                ReconciliationAction.CONTINUE_NORMAL_WORKFLOW);
    }

    private boolean isSelf(ReconciliationCandidate a, ReconciliationCandidate b) {
        return a.announcementId().equals(b.announcementId()) && a.versionNumber() == b.versionNumber();
    }

    private ReconciliationCandidate firstAuthoritative(List<ReconciliationCandidate> matches) {
        return matches.stream()
                .filter(c -> c.publicationStatus() == PublicationStatus.PUBLISHED)
                .findFirst()
                .orElse(null);
    }
}
