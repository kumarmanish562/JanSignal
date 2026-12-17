package com.nobitech.jansignal.reconciliation.engine;

import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.reconciliation.comparison.StructuredFactComparator;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryResult;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryStatus;
import com.nobitech.jansignal.reconciliation.domain.ContradictionDetectionResult;
import com.nobitech.jansignal.reconciliation.domain.ContradictionDetectionStatus;
import com.nobitech.jansignal.reconciliation.domain.ContradictionType;
import com.nobitech.jansignal.reconciliation.domain.FactEquivalenceResult;
import com.nobitech.jansignal.reconciliation.domain.FieldDifference;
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

public final class ContradictionDetectionEngine {

    private static final Set<String> EXCLUSIVE_DOMAIN_ATTRS = Set.of(
            "platform", "gate", "room", "hall", "stage", "counter", "serviceStatus", "status");

    private final StructuredFactComparator comparator;

    public ContradictionDetectionEngine() {
        this(new StructuredFactComparator());
    }

    public ContradictionDetectionEngine(StructuredFactComparator comparator) {
        this.comparator = comparator;
    }

    public ContradictionDetectionResult detect(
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

        List<ReconciliationCandidate> conflicting = new ArrayList<>();
        List<ReconciliationCandidate> authoritativeConflicts = new ArrayList<>();
        Set<ContradictionType> types = new LinkedHashSet<>();
        List<FieldDifference> allConflicts = new ArrayList<>();
        Set<ReconciliationReasonCode> reasons = new LinkedHashSet<>();
        boolean sawCompatibleDiff = false;
        boolean sawInsufficient = false;

        for (ReconciliationCandidate existing : discovery.candidates()) {
            if (isSelf(incoming, existing)) {
                continue;
            }
            if (!incoming.tenantId().equals(existing.tenantId())
                    || !incoming.venueId().equals(existing.venueId())) {
                continue;
            }
            if (!sameSubjectOccurrence(incoming, existing)) {
                continue;
            }

            FactEquivalenceResult eq = comparator.compare(incoming, existing, domainType, customDomainKey);
            if (eq.outcome() == FactEquivalenceResult.Outcome.INSUFFICIENT_EVIDENCE) {
                sawInsufficient = true;
                continue;
            }

            List<FieldDifference> candidateConflicts = new ArrayList<>();
            for (FieldDifference diff : eq.differences()) {
                if (diff.currentValue() == null || diff.candidateValue() == null) {
                    sawCompatibleDiff = true;
                    continue;
                }
                if ("location".equals(diff.field())) {
                    types.add(ContradictionType.LOCATION_CONFLICT);
                    reasons.add(ReconciliationReasonCode.CONFLICTING_LOCATION);
                    candidateConflicts.add(diff);
                } else if ("scheduledTime".equals(diff.field())) {
                    types.add(ContradictionType.SCHEDULE_CONFLICT);
                    reasons.add(ReconciliationReasonCode.CONFLICTING_SCHEDULE);
                    candidateConflicts.add(diff);
                } else if (diff.field().startsWith("domainAttributes.")) {
                    String attr = diff.field().substring("domainAttributes.".length());
                    if ("serviceStatus".equals(attr) || "status".equals(attr)) {
                        types.add(ContradictionType.SERVICE_STATUS_CONFLICT);
                        reasons.add(ReconciliationReasonCode.CONFLICTING_SERVICE_STATUS);
                        candidateConflicts.add(diff);
                    } else if (EXCLUSIVE_DOMAIN_ATTRS.contains(attr)) {
                        types.add(ContradictionType.DOMAIN_ATTRIBUTE_CONFLICT);
                        reasons.add(ReconciliationReasonCode.CONFLICTING_LOCATION);
                        candidateConflicts.add(diff);
                    } else {
                        sawCompatibleDiff = true;
                    }
                } else {
                    sawCompatibleDiff = true;
                }
            }

            if (!candidateConflicts.isEmpty()) {
                conflicting.add(existing);
                if (existing.publicationStatus() == PublicationStatus.PUBLISHED) {
                    authoritativeConflicts.add(existing);
                }
                allConflicts.addAll(candidateConflicts);
            }
        }

        if (!conflicting.isEmpty()) {
            reasons.add(ReconciliationReasonCode.SAME_SUBJECT_OCCURRENCE);
            if (conflicting.size() > 1) {
                reasons.add(ReconciliationReasonCode.MULTIPLE_PLAUSIBLE_CANDIDATES);
            }
            return new ContradictionDetectionResult(
                    ContradictionDetectionStatus.CONTRADICTION_FOUND,
                    ReconciliationOutcome.CONTRADICTION,
                    conflicting,
                    authoritativeConflicts,
                    List.copyOf(types),
                    allConflicts,
                    List.copyOf(reasons),
                    incomplete,
                    true,
                    ReconciliationAction.REVIEW_CONFLICT);
        }

        if (sawInsufficient || incomplete) {
            return new ContradictionDetectionResult(
                    ContradictionDetectionStatus.INCONCLUSIVE,
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(ReconciliationReasonCode.INSUFFICIENT_EVIDENCE),
                    incomplete,
                    true,
                    ReconciliationAction.REQUEST_CLARIFICATION);
        }

        if (sawCompatibleDiff) {
            return new ContradictionDetectionResult(
                    ContradictionDetectionStatus.COMPATIBLE_INFORMATION,
                    ReconciliationOutcome.COMPATIBLE_UPDATE,
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(ReconciliationReasonCode.COMPATIBLE_ADDITIONAL_INFORMATION),
                    false,
                    false,
                    ReconciliationAction.CONTINUE_NORMAL_WORKFLOW);
        }

        return new ContradictionDetectionResult(
                ContradictionDetectionStatus.NO_CONTRADICTION_OBSERVED,
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(ReconciliationReasonCode.NO_RELEVANT_CANDIDATE),
                false,
                false,
                ReconciliationAction.CONTINUE_NORMAL_WORKFLOW);
    }

    private boolean isSelf(ReconciliationCandidate a, ReconciliationCandidate b) {
        return a.announcementId().equals(b.announcementId()) && a.versionNumber() == b.versionNumber();
    }

    private boolean sameSubjectOccurrence(ReconciliationCandidate a, ReconciliationCandidate b) {
        if (a.subjectIdentity() == null || b.subjectIdentity() == null) {
            return false;
        }
        return Objects.equals(a.subjectIdentity().subjectType(), b.subjectIdentity().subjectType())
                && Objects.equals(a.subjectIdentity().subjectIdentifier(), b.subjectIdentity().subjectIdentifier())
                && Objects.equals(a.subjectIdentity().occurrenceKey(), b.subjectIdentity().occurrenceKey());
    }
}
