package com.nobitech.jansignal.reconciliation.comparison;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.reconciliation.domain.CanonicalAnnouncementFacts;
import com.nobitech.jansignal.reconciliation.domain.FactEquivalenceResult;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ReconciliationFingerprintTests {

    private final CanonicalFactNormalizer normalizer = new CanonicalFactNormalizer();
    private final ReconciliationFingerprintService fingerprintService = new ReconciliationFingerprintService();
    private final StructuredFactComparator comparator = new StructuredFactComparator(normalizer, fingerprintService);
    private final Instant now = Instant.parse("2026-12-17T16:00:00Z");

    @Test
    void whitespaceAndMapOrderNormalizeToIdenticalFingerprints() {
        Map<String, String> attrs1 = new LinkedHashMap<>();
        attrs1.put("trainNumber", "12855");
        attrs1.put("platform", "2");

        Map<String, String> attrs2 = new LinkedHashMap<>();
        attrs2.put("platform", " 2 ");
        attrs2.put("trainNumber", "12855");

        ReconciliationCandidate c1 = candidate("t1", "v1", "12855", "DEMO-001", "Platform 2", "Proceed", attrs1, "fp-1");
        ReconciliationCandidate c2 = candidate("t1", "v1", "12855", "DEMO-001", "  Platform   2 ", " Proceed ", attrs2, "fp-2");

        FactEquivalenceResult res = comparator.compare(c1, c2, DomainType.RAILWAY, null);
        assertThat(res.outcome()).isEqualTo(FactEquivalenceResult.Outcome.EQUIVALENT);
        assertThat(res.leftFactFingerprint()).isEqualTo(res.rightFactFingerprint());
        assertThat(res.exactContentMatch()).isFalse();
        assertThat(res.differences()).isEmpty();
    }

    @Test
    void platform2VsPlatform4AndLeadingZerosRemainDistinct() {
        ReconciliationCandidate p2 = candidate("t1", "v1", "12855", "DEMO-001", "Platform 2", "Proceed", Map.of(), "fp-1");
        ReconciliationCandidate p4 = candidate("t1", "v1", "12855", "DEMO-001", "Platform 4", "Proceed", Map.of(), "fp-2");
        ReconciliationCandidate leadingZero = candidate("t1", "v1", "012855", "DEMO-001", "Platform 2", "Proceed", Map.of(), "fp-3");

        FactEquivalenceResult diffLoc = comparator.compare(p2, p4, DomainType.RAILWAY, null);
        assertThat(diffLoc.outcome()).isEqualTo(FactEquivalenceResult.Outcome.DIFFERENT);
        assertThat(diffLoc.differences()).anyMatch(d -> "location".equals(d.field()));

        FactEquivalenceResult diffZero = comparator.compare(p2, leadingZero, DomainType.RAILWAY, null);
        assertThat(diffZero.outcome()).isEqualTo(FactEquivalenceResult.Outcome.DIFFERENT);
        assertThat(diffZero.differences()).anyMatch(d -> "subjectIdentifier".equals(d.field()));
    }

    @Test
    void crossTenantCrossVenueAndInsufficientEvidenceAreHandledSafely() {
        ReconciliationCandidate t1 = candidate("t1", "v1", "AI-402", "FLT-1", "Gate B12", "Board", Map.of(), "fp-1");
        ReconciliationCandidate t2 = candidate("t2", "v1", "AI-402", "FLT-1", "Gate B12", "Board", Map.of(), "fp-1");

        FactEquivalenceResult crossTenant = comparator.compare(t1, t2, DomainType.AIRPORT, null);
        assertThat(crossTenant.outcome()).isEqualTo(FactEquivalenceResult.Outcome.DIFFERENT);
        assertThat(crossTenant.differences()).anyMatch(d -> "scope".equals(d.field()));

        ReconciliationCandidate empty1 = candidate("t1", "v1", "AI-402", "FLT-1", null, null, Map.of(), "fp-1");
        ReconciliationCandidate empty2 = candidate("t1", "v1", "AI-402", "FLT-1", null, null, Map.of(), "fp-1");
        FactEquivalenceResult insufficient = comparator.compare(empty1, empty2, DomainType.AIRPORT, null);
        assertThat(insufficient.outcome()).isEqualTo(FactEquivalenceResult.Outcome.INSUFFICIENT_EVIDENCE);
    }

    @Test
    void unicodeHindiTextIsPreserved() {
        ReconciliationCandidate hi = candidate("t1", "v1", "12855", "DEMO-001", "प्लेटफ़ॉर्म 2", "कृपया जाएं", Map.of(), "fp-hi");
        CanonicalAnnouncementFacts facts = normalizer.normalize(hi, DomainType.RAILWAY, null);
        assertThat(facts.location()).isEqualTo("प्लेटफ़ॉर्म 2");
        assertThat(facts.requiredAction()).isEqualTo("कृपया जाएं");
    }

    private ReconciliationCandidate candidate(
            String tenantId, String venueId, String subjectId, String occKey,
            String location, String action, Map<String, String> attrs, String contentFp) {
        AnnouncementContent content = new AnnouncementContent(
                "Title", "Message", location, null, action,
                AnnouncementPriority.HIGH, "en", attrs, now.plusSeconds(3600));
        SubjectIdentity sub = SubjectIdentity.from(
                tenantId, venueId, DomainType.RAILWAY, null,
                new SubjectReference("TRAIN", subjectId, occKey, subjectId));
        return new ReconciliationCandidate(
                tenantId, venueId, "ann-1", 1, sub,
                AnnouncementCategory.PLATFORM_CHANGE, content, contentFp,
                VerificationStatus.VERIFIED, PublicationStatus.PUBLISHED, 1L, null, now, now.plusSeconds(3600));
    }
}
