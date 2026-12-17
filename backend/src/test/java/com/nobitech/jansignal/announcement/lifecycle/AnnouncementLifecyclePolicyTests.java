package com.nobitech.jansignal.announcement.lifecycle;

import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.announcement.validation.AnnouncementValidator;
import com.nobitech.jansignal.announcement.validation.DomainPolicy;
import com.nobitech.jansignal.announcement.validation.DomainPolicyRegistry;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.publication.domain.CurrentPublication;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnnouncementLifecyclePolicyTests {

    private final DomainPolicyRegistry registry = new DomainPolicyRegistry();
    private final AnnouncementLifecyclePolicy policy = new AnnouncementLifecyclePolicy(new AnnouncementValidator());
    private final Instant now = Instant.parse("2026-12-17T10:00:00Z");
    private final ActorIdentity verifier = new ActorIdentity("https://cognito.local/pool1", "ver-1");

    @ParameterizedTest
    @CsvSource({
            "DRAFT, PUBLISHED",
            "PENDING_VERIFICATION, PUBLISHED",
            "REJECTED, PUBLISHED",
            "WITHDRAWN, PUBLISHED"
    })
    void rejectsInvalidDualStateCombinations(VerificationStatus v, PublicationStatus p) {
        assertThatThrownBy(() -> policy.assertValidDualState(v, p))
                .isInstanceOf(BusinessConflictException.class);
    }

    @Test
    void enforcesDraftEditSubmissionVerificationAndPublicationRules() {
        DomainPolicy rail = registry.resolve(DomainType.RAILWAY, null);
        SubjectReference subj = new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855");
        AnnouncementContent content = new AnnouncementContent("Platform 4", "Moved to Platform 4", "Platform 4", "10:30", "Board", AnnouncementPriority.HIGH, "en", Map.of("trainNumber", "12855", "platform", "4"), now.plusSeconds(3600));
        Announcement ann = new Announcement("a1", "t1", "v1", DomainType.RAILWAY, AnnouncementCategory.PLATFORM_CHANGE, subj, 1, 0, 0, 1L, 0L, "op-1", now, now);

        AnnouncementVersion draft = new AnnouncementVersion("a1", 1, content, VerificationStatus.DRAFT, PublicationStatus.NOT_PUBLISHED, null, 1L, null, "op-1", now);
        policy.validateDraftEdit(draft, 1L, rail, AnnouncementCategory.PLATFORM_CHANGE, subj, content, now);
        policy.validateSubmission(draft, 1L, rail, AnnouncementCategory.PLATFORM_CHANGE, subj, now);

        assertThatThrownBy(() -> policy.validateVerification(draft, "fp1", verifier))
                .isInstanceOf(BusinessConflictException.class);

        AnnouncementVersion pending = new AnnouncementVersion("a1", 1, content, VerificationStatus.PENDING_VERIFICATION, PublicationStatus.NOT_PUBLISHED, "fp1", 1L, null, "op-1", now);
        assertThatThrownBy(() -> policy.validateDraftEdit(pending, 1L, rail, AnnouncementCategory.PLATFORM_CHANGE, subj, content, now))
                .isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> policy.validateVerification(pending, "wrong-fp", verifier))
                .isInstanceOf(BusinessConflictException.class);
        policy.validateVerification(pending, "fp1", verifier);
        policy.validateRejection(pending, "Incorrect platform", verifier);

        AnnouncementVersion verified = new AnnouncementVersion("a1", 1, content, VerificationStatus.VERIFIED, PublicationStatus.NOT_PUBLISHED, "fp1", 1L, null, "op-1", now);
        policy.validateInitialPublication(ann, verified, rail, now);
    }

    @Test
    void enforcesSupersessionWithdrawalExpirationAndVersionOverflow() {
        SubjectReference subj = new SubjectReference("FLIGHT", "AI-402", "2026-12-17", "AI-402");
        Instant exp = now.plusSeconds(600);
        AnnouncementContent content = new AnnouncementContent("Gate B12", "Gate B12", "Gate B12", "11:00", "Board", AnnouncementPriority.HIGH, "en", Map.of("flight", "AI-402", "gate", "B12"), exp);
        Announcement ann = new Announcement("a1", "t1", "v1", DomainType.AIRPORT, AnnouncementCategory.GATE_CHANGE, subj, 999_999, 1, 1, 2L, 1L, "op-1", now, now);

        assertThatThrownBy(() -> policy.validateVersionAllocation(ann, 2L))
                .isInstanceOf(BusinessConflictException.class);

        CurrentPublication current = new CurrentPublication("a1", "t1", "v1", 1, 1L, AnnouncementCategory.GATE_CHANGE, content, subj, "fp1", now);
        AnnouncementVersion v2Verified = new AnnouncementVersion("a1", 2, content, VerificationStatus.VERIFIED, PublicationStatus.NOT_PUBLISHED, "fp2", 1L, null, "op-1", now);

        assertThatThrownBy(() -> policy.validateSupersession(ann, current, v2Verified, false, now))
                .isInstanceOf(BusinessConflictException.class);
        policy.validateSupersession(ann, current, v2Verified, true, now);

        AnnouncementVersion v1Published = new AnnouncementVersion("a1", 1, content, VerificationStatus.VERIFIED, PublicationStatus.PUBLISHED, "fp1", 1L, null, "op-1", now);
        assertThatThrownBy(() -> policy.validatePublishedWithdrawal(v1Published, current, 1L, " "))
                .isInstanceOf(BusinessConflictException.class);
        policy.validatePublishedWithdrawal(v1Published, current, 1L, "Departed");

        assertThatThrownBy(() -> policy.validateExpiration(v1Published, current, 1L, exp.minusSeconds(1)))
                .isInstanceOf(BusinessConflictException.class);
        policy.validateExpiration(v1Published, current, 1L, exp);
    }
}
