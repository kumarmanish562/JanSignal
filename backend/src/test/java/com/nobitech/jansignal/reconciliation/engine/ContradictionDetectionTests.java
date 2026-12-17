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
import com.nobitech.jansignal.reconciliation.domain.ContradictionDetectionStatus;
import com.nobitech.jansignal.reconciliation.domain.ContradictionType;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationOutcome;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationReasonCode;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ContradictionDetectionTests {

    private final ContradictionDetectionEngine engine = new ContradictionDetectionEngine();
    private final Instant now = Instant.parse("2026-12-17T16:00:00Z");

    @Test
    void detectsLocationScheduleAndServiceStatusContradictions() {
        ReconciliationCandidate p2 = candidate("t1", "v1", "ann-1", 1, "12855", "DEMO-001", "Platform 2", "10:00", Map.of("serviceStatus", "OPERATING"), PublicationStatus.PUBLISHED, 1L);
        ReconciliationCandidate p4 = candidate("t1", "v1", "ann-1", 2, "12855", "DEMO-001", "Platform 4", "11:00", Map.of("serviceStatus", "CANCELLED"), PublicationStatus.NOT_PUBLISHED, null);

        CandidateDiscoveryResult discovery = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.AUTHORITATIVE_FOUND, p2, List.of(p2), List.of(), false, true, false);

        ContradictionDetectionResult res = engine.detect(p4, discovery, DomainType.RAILWAY, null);
        assertThat(res.status()).isEqualTo(ContradictionDetectionStatus.CONTRADICTION_FOUND);
        assertThat(res.outcome()).isEqualTo(ReconciliationOutcome.CONTRADICTION);
        assertThat(res.requiresHumanReview()).isTrue();
        assertThat(res.canAuthorizePublicationMutation()).isFalse();
        assertThat(res.contradictionTypes()).containsExactlyInAnyOrder(
                ContradictionType.LOCATION_CONFLICT,
                ContradictionType.SCHEDULE_CONFLICT,
                ContradictionType.SERVICE_STATUS_CONFLICT);
        assertThat(res.reasons()).contains(
                ReconciliationReasonCode.CONFLICTING_LOCATION,
                ReconciliationReasonCode.CONFLICTING_SCHEDULE,
                ReconciliationReasonCode.CONFLICTING_SERVICE_STATUS);
    }

    @Test
    void compatibleAdditionalInformationAndMissingLocationDoNotFalseConflict() {
        ReconciliationCandidate existing = candidate("t1", "v1", "ann-1", 1, "12855", "DEMO-001", "Platform 2", null, Map.of(), PublicationStatus.PUBLISHED, 1L);
        ReconciliationCandidate delayUpdate = candidate("t1", "v1", "ann-2", 1, "12855", "DEMO-001", null, "Delayed 30m", Map.of(), PublicationStatus.NOT_PUBLISHED, null);

        CandidateDiscoveryResult discovery = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.AUTHORITATIVE_FOUND, existing, List.of(existing), List.of(), false, true, false);

        ContradictionDetectionResult res = engine.detect(delayUpdate, discovery, DomainType.RAILWAY, null);
        assertThat(res.status()).isEqualTo(ContradictionDetectionStatus.COMPATIBLE_INFORMATION);
        assertThat(res.outcome()).isEqualTo(ReconciliationOutcome.COMPATIBLE_UPDATE);
        assertThat(res.requiresHumanReview()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = DomainType.class, mode = EnumSource.Mode.EXCLUDE, names = "CUSTOM")
    void universalEngineDetectsLocationConflictAcrossAllSixDomains(DomainType domainType) {
        ReconciliationCandidate existing = candidate("t1", "v1", "ann-1", 1, "SUBJ-1", "OCC-1", "Loc A", "10:00", Map.of(), PublicationStatus.PUBLISHED, 1L);
        ReconciliationCandidate incoming = candidate("t1", "v1", "ann-2", 1, "SUBJ-1", "OCC-1", "Loc B", "10:00", Map.of(), PublicationStatus.NOT_PUBLISHED, null);
        CandidateDiscoveryResult discovery = new CandidateDiscoveryResult(
                CandidateDiscoveryStatus.AUTHORITATIVE_FOUND, existing, List.of(existing), List.of(), false, true, false);

        ContradictionDetectionResult res = engine.detect(incoming, discovery, domainType, null);
        assertThat(res.status()).isEqualTo(ContradictionDetectionStatus.CONTRADICTION_FOUND);
        assertThat(res.contradictionTypes()).contains(ContradictionType.LOCATION_CONFLICT);
    }

    private ReconciliationCandidate candidate(
            String t, String v, String annId, int ver, String subId, String occ,
            String loc, String scheduled, Map<String, String> attrs, PublicationStatus pubStatus, Long pubRev) {
        AnnouncementContent content = new AnnouncementContent(
                "Title", "Message", loc, scheduled, "Proceed",
                AnnouncementPriority.HIGH, "en", attrs, now.plusSeconds(3600));
        SubjectIdentity sub = SubjectIdentity.from(t, v, DomainType.RAILWAY, null,
                new SubjectReference("SUBJ", subId, occ, subId));
        return new ReconciliationCandidate(
                t, v, annId, ver, sub, AnnouncementCategory.PLATFORM_CHANGE,
                content, "fp-" + ver, VerificationStatus.VERIFIED, pubStatus, pubRev, null, now, now.plusSeconds(3600));
    }
}
