package com.nobitech.jansignal.reconciliation.engine;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryResult;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryStatus;
import com.nobitech.jansignal.reconciliation.domain.DuplicateDetectionResult;
import com.nobitech.jansignal.reconciliation.domain.DuplicateDetectionStatus;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationOutcome;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DuplicateDetectionTests {

    private final DuplicateDetectionEngine engine = new DuplicateDetectionEngine();
    private final Instant now = Instant.parse("2026-12-17T16:00:00Z");

    @Test
    void detectsExactAndSemanticDuplicatesAndExcludesDifferentFacts() {
        ReconciliationCandidate existing = candidate("t1", "v1", "ann-1", 1, "12855", "DEMO-001", "Platform 2", "fp-exact", PublicationStatus.PUBLISHED, 1L);
        CandidateDiscoveryResult discovery = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.AUTHORITATIVE_FOUND, existing, List.of(existing), List.of(), false, true, false);

        // Exact duplicate
        ReconciliationCandidate exactIncoming = candidate("t1", "v1", "ann-2", 1, "12855", "DEMO-001", "Platform 2", "fp-exact", PublicationStatus.NOT_PUBLISHED, null);
        DuplicateDetectionResult exactRes = engine.detect(exactIncoming, discovery, DomainType.RAILWAY, null);
        assertThat(exactRes.status()).isEqualTo(DuplicateDetectionStatus.EXACT_MATCH);
        assertThat(exactRes.outcome()).isEqualTo(ReconciliationOutcome.EXACT_DUPLICATE);
        assertThat(exactRes.authoritativeMatch()).isEqualTo(existing);
        assertThat(exactRes.canAuthorizePublicationMutation()).isFalse();

        // Semantic duplicate (different fingerprint, same structured facts)
        ReconciliationCandidate semanticIncoming = candidate("t1", "v1", "ann-2", 1, "12855", "DEMO-001", "  Platform   2 ", "fp-different", PublicationStatus.NOT_PUBLISHED, null);
        DuplicateDetectionResult semRes = engine.detect(semanticIncoming, discovery, DomainType.RAILWAY, null);
        assertThat(semRes.status()).isEqualTo(DuplicateDetectionStatus.STRUCTURED_EQUIVALENCE_MATCH);
        assertThat(semRes.outcome()).isEqualTo(ReconciliationOutcome.SEMANTIC_DUPLICATE);

        // Non-duplicate (Platform 4)
        ReconciliationCandidate diffIncoming = candidate("t1", "v1", "ann-2", 1, "12855", "DEMO-001", "Platform 4", "fp-p4", PublicationStatus.NOT_PUBLISHED, null);
        DuplicateDetectionResult diffRes = engine.detect(diffIncoming, discovery, DomainType.RAILWAY, null);
        assertThat(diffRes.status()).isEqualTo(DuplicateDetectionStatus.NO_DUPLICATE_MATCH);
        assertThat(diffRes.outcome()).isNull();
    }

    @Test
    void incompleteDiscoveryOrMissingEvidenceReturnsInconclusive() {
        ReconciliationCandidate incoming = candidate("t1", "v1", "ann-1", 1, "12855", "DEMO-001", null, "fp-1", PublicationStatus.NOT_PUBLISHED, null);
        CandidateDiscoveryResult bounded = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.BOUNDED_INCOMPLETE, null, List.of(), List.of(), true, false, true);

        DuplicateDetectionResult res = engine.detect(incoming, bounded, DomainType.RAILWAY, null);
        assertThat(res.status()).isEqualTo(DuplicateDetectionStatus.INCONCLUSIVE);
        assertThat(res.discoveryIncomplete()).isTrue();
        assertThat(res.requiresHumanReview()).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = DomainType.class, mode = EnumSource.Mode.EXCLUDE, names = "CUSTOM")
    void universalEngineSupportsAllSixDomains(DomainType domainType) {
        ReconciliationCandidate existing = candidate("t1", "v1", "ann-1", 1, "SUBJ-1", "OCC-1", "Loc A", "fp-1", PublicationStatus.PUBLISHED, 1L);
        ReconciliationCandidate incoming = candidate("t1", "v1", "ann-2", 1, "SUBJ-1", "OCC-1", "Loc A", "fp-1", PublicationStatus.NOT_PUBLISHED, null);
        CandidateDiscoveryResult discovery = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.AUTHORITATIVE_FOUND, existing, List.of(existing), List.of(), false, true, false);

        DuplicateDetectionResult res = engine.detect(incoming, discovery, domainType, null);
        assertThat(res.status()).isEqualTo(DuplicateDetectionStatus.EXACT_MATCH);
    }

    private ReconciliationCandidate candidate(
            String t, String v, String annId, int ver, String subId, String occ,
            String loc, String fp, PublicationStatus pubStatus, Long pubRev) {
        AnnouncementContent content = new AnnouncementContent(
                "Title", "Message", loc, null, loc == null ? null : "Proceed",
                AnnouncementPriority.HIGH, "en", Map.of(), now.plusSeconds(3600));
        SubjectIdentity sub = SubjectIdentity.from(t, v, DomainType.RAILWAY, null,
                new SubjectReference("SUBJ", subId, occ, subId));
        return new ReconciliationCandidate(
                t, v, annId, ver, sub, AnnouncementCategory.PLATFORM_CHANGE,
                content, fp, VerificationStatus.VERIFIED, pubStatus, pubRev, null, now, now.plusSeconds(3600));
    }
}
