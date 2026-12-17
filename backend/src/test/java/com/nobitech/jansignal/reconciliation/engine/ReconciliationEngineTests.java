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
import com.nobitech.jansignal.reconciliation.domain.CorrectionEvidence;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationOutcome;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationResult;
import com.nobitech.jansignal.reconciliation.domain.TemporalEvidence;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ReconciliationEngineTests {

    private final ReconciliationEngine engine = new ReconciliationEngine();
    private final Instant now = Instant.parse("2026-12-17T16:00:00Z");

    @Test
    void authoritativeContradictionTakesPrecedenceOverHistoricalDuplicate() {
        ReconciliationCandidate histP2 = candidate("t1", "v1", "ann-1", 1, "Platform 2", "fp-p2", PublicationStatus.SUPERSEDED, null);
        ReconciliationCandidate currP4 = candidate("t1", "v1", "ann-1", 2, "Platform 4", "fp-p4", PublicationStatus.PUBLISHED, 2L);
        ReconciliationCandidate incomingP2 = candidate("t1", "v1", "ann-2", 1, "Platform 2", "fp-p2", PublicationStatus.NOT_PUBLISHED, null);

        CandidateDiscoveryResult discovery = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.AUTHORITATIVE_FOUND, currP4, List.of(currP4, histP2), List.of(), false, true, false);

        ReconciliationResult res = engine.reconcile(
                incomingP2, discovery, DomainType.RAILWAY, null,
                TemporalEvidence.fromCandidate(incomingP2, false), null, now);

        assertThat(res.outcome()).isEqualTo(ReconciliationOutcome.CONTRADICTION);
        assertThat(res.requiresHumanReview()).isTrue();
        assertThat(res.canAuthorizePublicationMutation()).isFalse();
    }

    @Test
    void correctionCandidateAndNewAnnouncementOutcomesAreSelectedDeterministically() {
        ReconciliationCandidate currP2 = candidate("t1", "v1", "ann-1", 1, "Platform 2", "fp-p2", PublicationStatus.PUBLISHED, 1L);
        ReconciliationCandidate corrP4 = candidate("t1", "v1", "ann-1", 2, "Platform 4", "fp-p4", PublicationStatus.NOT_PUBLISHED, null);

        CandidateDiscoveryResult discovery = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.AUTHORITATIVE_FOUND, currP2, List.of(currP2), List.of(), false, true, false);

        ReconciliationResult corrRes = engine.reconcile(
                corrP4, discovery, DomainType.RAILWAY, null,
                TemporalEvidence.fromCandidate(corrP4, false),
                new CorrectionEvidence(true, "ann-1", 1, true), now);
        assertThat(corrRes.outcome()).isEqualTo(ReconciliationOutcome.CORRECTION_CANDIDATE);
        assertThat(corrRes.requiresHumanReview()).isTrue();

        CandidateDiscoveryResult empty = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.NO_CANDIDATES_OBSERVED, null, List.of(), List.of(), false, false, false);
        ReconciliationResult newRes = engine.reconcile(
                currP2, empty, DomainType.RAILWAY, null,
                TemporalEvidence.fromCandidate(currP2, false), null, now);
        assertThat(newRes.outcome()).isEqualTo(ReconciliationOutcome.NEW_ANNOUNCEMENT);
        assertThat(newRes.requiresHumanReview()).isFalse();
    }

    private ReconciliationCandidate candidate(
            String t, String v, String annId, int ver, String loc,
            String fp, PublicationStatus pubStatus, Long pubRev) {
        AnnouncementContent content = new AnnouncementContent(
                "Title", "Message", loc, null, "Proceed",
                AnnouncementPriority.HIGH, "en", Map.of(), now.plusSeconds(3600));
        SubjectIdentity sub = SubjectIdentity.from(t, v, DomainType.RAILWAY, null,
                new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855"));
        return new ReconciliationCandidate(
                t, v, annId, ver, sub, AnnouncementCategory.PLATFORM_CHANGE,
                content, fp, VerificationStatus.VERIFIED, pubStatus, pubRev, null, now, now.plusSeconds(3600));
    }
}
