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
import com.nobitech.jansignal.reconciliation.domain.ContradictionDetectionResult;
import com.nobitech.jansignal.reconciliation.domain.CorrectionEvidence;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationOutcome;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationReasonCode;
import com.nobitech.jansignal.reconciliation.domain.TemporalEvidence;
import com.nobitech.jansignal.reconciliation.domain.TemporalReasoningResult;
import com.nobitech.jansignal.reconciliation.domain.TemporalRelation;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TemporalReasoningTests {

    private final ContradictionDetectionEngine contradictionEngine = new ContradictionDetectionEngine();
    private final TemporalReasoningEngine temporalEngine = new TemporalReasoningEngine();
    private final CorrectionDetectionEngine correctionEngine = new CorrectionDetectionEngine(temporalEngine);

    private final Instant t1005 = Instant.parse("2026-12-17T10:05:00Z");
    private final Instant t1015 = Instant.parse("2026-12-17T10:15:00Z");
    private final Instant t1020 = Instant.parse("2026-12-17T10:20:00Z");

    @Test
    void olderSourceEventReceivedLaterProducesStaleInformation() {
        ReconciliationCandidate currentP4 = candidate("t1", "v1", "ann-1", 1, "Platform 4", t1015, t1015.plusSeconds(60), PublicationStatus.PUBLISHED, 1L);
        ReconciliationCandidate lateP2 = candidate("t1", "v1", "ann-2", 1, "Platform 2", t1005, t1020, PublicationStatus.NOT_PUBLISHED, null);

        CandidateDiscoveryResult discovery = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.AUTHORITATIVE_FOUND, currentP4, List.of(currentP4), List.of(), false, true, false);
        ContradictionDetectionResult contradictions = contradictionEngine.detect(lateP2, discovery, DomainType.RAILWAY, null);

        TemporalReasoningResult result = correctionEngine.evaluate(
                lateP2, TemporalEvidence.fromCandidate(lateP2, true),
                contradictions, TemporalEvidence.fromCandidate(currentP4, true), null);

        assertThat(result.relation()).isEqualTo(TemporalRelation.BEFORE);
        assertThat(result.outcome()).isEqualTo(ReconciliationOutcome.STALE_INFORMATION);
        assertThat(result.reasons()).contains(ReconciliationReasonCode.OLDER_SOURCE_EVENT);
        assertThat(result.requiresHumanReview()).isTrue();
        assertThat(result.canAuthorizePublicationMutation()).isFalse();
    }

    @Test
    void explicitCorrectionWithNewerSourceEventProducesCorrectionCandidateRequiringReview() {
        ReconciliationCandidate currentP2 = candidate("t1", "v1", "ann-1", 1, "Platform 2", t1005, t1005.plusSeconds(60), PublicationStatus.PUBLISHED, 1L);
        ReconciliationCandidate correctionP4 = candidate("t1", "v1", "ann-1", 2, "Platform 4", t1015, t1015.plusSeconds(60), PublicationStatus.NOT_PUBLISHED, null);

        CandidateDiscoveryResult discovery = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.AUTHORITATIVE_FOUND, currentP2, List.of(currentP2), List.of(), false, true, false);
        ContradictionDetectionResult contradictions = contradictionEngine.detect(correctionP4, discovery, DomainType.RAILWAY, null);

        TemporalReasoningResult result = correctionEngine.evaluate(
                correctionP4, TemporalEvidence.fromCandidate(correctionP4, true),
                contradictions, TemporalEvidence.fromCandidate(currentP2, true),
                new CorrectionEvidence(true, "ann-1", 1, true));

        assertThat(result.relation()).isEqualTo(TemporalRelation.AFTER);
        assertThat(result.outcome()).isEqualTo(ReconciliationOutcome.CORRECTION_CANDIDATE);
        assertThat(result.reasons()).contains(ReconciliationReasonCode.EXPLICIT_CORRECTION_INDICATOR);
        assertThat(result.requiresHumanReview()).isTrue();
        assertThat(result.canAuthorizePublicationMutation()).isFalse();
    }

    @Test
    void missingOrUnreliableSourceTimestampsPreserveUnresolvedContradiction() {
        ReconciliationCandidate currentP2 = candidate("t1", "v1", "ann-1", 1, "Platform 2", null, t1005, PublicationStatus.PUBLISHED, 1L);
        ReconciliationCandidate incomingP4 = candidate("t1", "v1", "ann-2", 1, "Platform 4", null, t1020, PublicationStatus.NOT_PUBLISHED, null);

        CandidateDiscoveryResult discovery = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.AUTHORITATIVE_FOUND, currentP2, List.of(currentP2), List.of(), false, true, false);
        ContradictionDetectionResult contradictions = contradictionEngine.detect(incomingP4, discovery, DomainType.RAILWAY, null);

        TemporalReasoningResult result = correctionEngine.evaluate(
                incomingP4, TemporalEvidence.fromCandidate(incomingP4, false),
                contradictions, TemporalEvidence.fromCandidate(currentP2, false), null);

        assertThat(result.relation()).isEqualTo(TemporalRelation.UNKNOWN);
        assertThat(result.outcome()).isEqualTo(ReconciliationOutcome.CONTRADICTION);
        assertThat(result.requiresHumanReview()).isTrue();
    }

    private ReconciliationCandidate candidate(
            String t, String v, String annId, int ver, String loc,
            Instant sourceOccurredAt, Instant receivedAt, PublicationStatus pubStatus, Long pubRev) {
        AnnouncementContent content = new AnnouncementContent(
                "Title", "Message", loc, null, "Proceed",
                AnnouncementPriority.HIGH, "en", Map.of(), t1020.plusSeconds(3600));
        SubjectIdentity sub = SubjectIdentity.from(t, v, DomainType.RAILWAY, null,
                new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855"));
        return new ReconciliationCandidate(
                t, v, annId, ver, sub, AnnouncementCategory.PLATFORM_CHANGE,
                content, "fp-" + ver, VerificationStatus.VERIFIED, pubStatus, pubRev,
                sourceOccurredAt, receivedAt, t1020.plusSeconds(3600));
    }
}
