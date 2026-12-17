package com.nobitech.jansignal.reconciliation.comparison;

import com.nobitech.jansignal.reconciliation.domain.CanonicalAnnouncementFacts;
import com.nobitech.jansignal.reconciliation.domain.FactEquivalenceResult;
import com.nobitech.jansignal.reconciliation.domain.FieldDifference;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.venue.domain.DomainType;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

public final class StructuredFactComparator {

    private final CanonicalFactNormalizer normalizer;
    private final ReconciliationFingerprintService fingerprintService;

    public StructuredFactComparator() {
        this(new CanonicalFactNormalizer(), new ReconciliationFingerprintService());
    }

    public StructuredFactComparator(
            CanonicalFactNormalizer normalizer,
            ReconciliationFingerprintService fingerprintService) {
        this.normalizer = normalizer;
        this.fingerprintService = fingerprintService;
    }

    public FactEquivalenceResult compare(
            ReconciliationCandidate left,
            ReconciliationCandidate right,
            DomainType domainType,
            String customDomainKey) {
        CanonicalAnnouncementFacts lf = normalizer.normalize(left, domainType, customDomainKey);
        CanonicalAnnouncementFacts rf = normalizer.normalize(right, domainType, customDomainKey);
        String lfp = fingerprintService.fingerprint(lf);
        String rfp = fingerprintService.fingerprint(rf);

        boolean exactContent = left.contentFingerprint() != null
                && !left.contentFingerprint().isBlank()
                && left.contentFingerprint().equals(right.contentFingerprint());

        if (!Objects.equals(lf.tenantId(), rf.tenantId())
                || !Objects.equals(lf.venueId(), rf.venueId())
                || !Objects.equals(lf.domainNamespace(), rf.domainNamespace())) {
            return new FactEquivalenceResult(
                    FactEquivalenceResult.Outcome.DIFFERENT, lfp, rfp, false,
                    List.of(new FieldDifference("scope", lf.tenantId() + "/" + lf.venueId(),
                            rf.tenantId() + "/" + rf.venueId(), "SCOPE_MISMATCH", true)),
                    "Cross-tenant, cross-venue, or cross-domain comparison");
        }

        if (hasInsufficientEvidence(lf) || hasInsufficientEvidence(rf)) {
            return new FactEquivalenceResult(
                    FactEquivalenceResult.Outcome.INSUFFICIENT_EVIDENCE, lfp, rfp, exactContent,
                    List.of(), "Insufficient structured operational facts for semantic equivalence");
        }

        List<FieldDifference> diffs = computeDifferences(lf, rf);
        if (diffs.isEmpty() && lfp.equals(rfp)) {
            return new FactEquivalenceResult(
                    FactEquivalenceResult.Outcome.EQUIVALENT, lfp, rfp, exactContent,
                    List.of(), "Structured operational facts match");
        }
        return new FactEquivalenceResult(
                FactEquivalenceResult.Outcome.DIFFERENT, lfp, rfp, exactContent,
                diffs, "Structured operational facts differ");
    }

    private boolean hasInsufficientEvidence(CanonicalAnnouncementFacts f) {
        return f.location() == null
                && f.scheduledTime() == null
                && f.requiredAction() == null
                && f.domainAttributes().isEmpty();
    }

    private List<FieldDifference> computeDifferences(CanonicalAnnouncementFacts l, CanonicalAnnouncementFacts r) {
        List<FieldDifference> diffs = new ArrayList<>();
        compareField(diffs, "subjectIdentifier", l.subjectIdentifier(), r.subjectIdentifier());
        compareField(diffs, "occurrenceKey", l.occurrenceKey(), r.occurrenceKey());
        compareField(diffs, "category", l.category().name(), r.category().name());
        compareField(diffs, "location", l.location(), r.location());
        compareField(diffs, "scheduledTime", l.scheduledTime(), r.scheduledTime());
        compareField(diffs, "requiredAction", l.requiredAction(), r.requiredAction());
        compareField(diffs, "priority", l.priority().name(), r.priority().name());
        compareField(diffs, "expiresAt",
                l.expiresAt() == null ? null : l.expiresAt().toString(),
                r.expiresAt() == null ? null : r.expiresAt().toString());

        Set<String> allKeys = new TreeSet<>();
        allKeys.addAll(l.domainAttributes().keySet());
        allKeys.addAll(r.domainAttributes().keySet());
        for (String key : allKeys) {
            compareField(diffs, "domainAttributes." + key,
                    l.domainAttributes().get(key), r.domainAttributes().get(key));
        }
        return diffs;
    }

    private void compareField(List<FieldDifference> diffs, String field, String left, String right) {
        if (!Objects.equals(left, right)) {
            diffs.add(new FieldDifference(field, left, right, "VALUE_CHANGED", true));
        }
    }
}
