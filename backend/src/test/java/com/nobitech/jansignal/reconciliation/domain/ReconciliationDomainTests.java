package com.nobitech.jansignal.reconciliation.domain;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.announcement.validation.DomainPolicyRegistry;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReconciliationDomainTests {

    private final DomainPolicyRegistry policyRegistry = new DomainPolicyRegistry();
    private final Instant now = Instant.parse("2026-12-17T16:00:00Z");

    @ParameterizedTest
    @EnumSource(value = ReconciliationOutcome.class, names = {"CONTRADICTION", "CORRECTION_CANDIDATE", "AMBIGUOUS"})
    void reviewRequiredOutcomesEnforceHumanReviewAndCannotDirectlyPublish(ReconciliationOutcome outcome) {
        ReconciliationCandidate candidate = sampleCandidate("t1", "v1", 1, PublicationStatus.NOT_PUBLISHED, null);
        assertThat(outcome.requiresHumanReview()).isTrue();
        assertThat(outcome.canDirectlyPublish()).isFalse();

        assertThatThrownBy(() -> new ReconciliationResult(
                outcome, candidate, List.of(), List.of(ReconciliationReasonCode.CONFLICTING_LOCATION),
                List.of(), ReconciliationAction.REVIEW_CONFLICT, false, now))
                .isInstanceOf(IllegalArgumentException.class);

        ReconciliationResult valid = new ReconciliationResult(
                outcome, candidate, List.of(), List.of(ReconciliationReasonCode.CONFLICTING_LOCATION),
                List.of(new FieldDifference("location", "Platform 2", "Platform 4", "VALUE_CHANGED", true)),
                ReconciliationAction.REVIEW_CONFLICT, true, now);
        assertThat(valid.canAuthorizePublicationMutation()).isFalse();
        assertThat(valid.reasons()).isUnmodifiable();
        assertThat(valid.differences()).isUnmodifiable();
    }

    @Test
    void invalidCandidateVersionPublishedWithoutRevisionAndCrossScopeAreRejected() {
        assertThatThrownBy(() -> sampleCandidate("t1", "v1", 0, PublicationStatus.NOT_PUBLISHED, null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> sampleCandidate("t1", "v1", 1, PublicationStatus.PUBLISHED, null))
                .isInstanceOf(IllegalArgumentException.class);

        ReconciliationCandidate incoming = sampleCandidate("t1", "v1", 1, PublicationStatus.NOT_PUBLISHED, null);
        ReconciliationCandidate otherTenant = sampleCandidate("t2", "v1", 1, PublicationStatus.PUBLISHED, 1L);
        ReconciliationCandidate otherVenue = sampleCandidate("t1", "v2", 1, PublicationStatus.PUBLISHED, 1L);

        assertThatThrownBy(() -> new ReconciliationContext(
                "t1", "v1", DomainType.RAILWAY, policyRegistry.resolve(DomainType.RAILWAY, null),
                incoming.subjectIdentity(), incoming, List.of(otherTenant), now))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new ReconciliationContext(
                "t1", "v1", DomainType.RAILWAY, policyRegistry.resolve(DomainType.RAILWAY, null),
                incoming.subjectIdentity(), incoming, List.of(otherVenue), now))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @EnumSource(value = DomainType.class, mode = EnumSource.Mode.EXCLUDE, names = "CUSTOM")
    void universalReconciliationContextSupportsAllDomainsAndGeneral(DomainType domainType) {
        ReconciliationCandidate candidate = sampleCandidate("t1", "v1", 1, PublicationStatus.NOT_PUBLISHED, null);
        ReconciliationContext ctx = new ReconciliationContext(
                "t1", "v1", domainType, policyRegistry.resolve(domainType, null),
                null, candidate, List.of(), now);
        assertThat(ctx.domainType()).isEqualTo(domainType);
        assertThat(ctx.existingCandidates()).isEmpty();
    }

    private ReconciliationCandidate sampleCandidate(
            String tenantId, String venueId, int version, PublicationStatus pubStatus, Long pubRev) {
        AnnouncementContent content = new AnnouncementContent(
                "Title", "Message", "Platform 2", null, "Proceed",
                AnnouncementPriority.HIGH, "en", Map.of(), now.plusSeconds(3600));
        SubjectIdentity subjectIdentity = SubjectIdentity.from(
                tenantId, venueId, DomainType.RAILWAY, null,
                new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855"));
        return new ReconciliationCandidate(
                tenantId, venueId, "ann-1", version, subjectIdentity,
                AnnouncementCategory.PLATFORM_CHANGE, content, "fp-1",
                VerificationStatus.DRAFT, pubStatus, pubRev, null, now, now.plusSeconds(3600));
    }
}
