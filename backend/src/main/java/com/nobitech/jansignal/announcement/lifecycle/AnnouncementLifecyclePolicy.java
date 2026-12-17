package com.nobitech.jansignal.announcement.lifecycle;

import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementValidity;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.announcement.validation.AnnouncementValidator;
import com.nobitech.jansignal.announcement.validation.DomainPolicy;
import com.nobitech.jansignal.announcement.validation.ValidationResult;
import com.nobitech.jansignal.announcement.validation.ValidationStage;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.publication.domain.CurrentPublication;

import java.time.Instant;
import java.util.Objects;

public class AnnouncementLifecyclePolicy {

    private final AnnouncementValidator validator;

    public AnnouncementLifecyclePolicy(AnnouncementValidator validator) {
        this.validator = Objects.requireNonNull(validator, "validator must not be null");
    }

    public void assertValidDualState(VerificationStatus v, PublicationStatus p) {
        if (v == null || p == null) {
            throw new BusinessConflictException("Verification and publication statuses must not be null");
        }
        boolean valid = switch (v) {
            case DRAFT, PENDING_VERIFICATION, REJECTED, WITHDRAWN -> p == PublicationStatus.NOT_PUBLISHED;
            case VERIFIED -> p == PublicationStatus.NOT_PUBLISHED
                    || p == PublicationStatus.PUBLISHED
                    || p == PublicationStatus.SUPERSEDED
                    || p == PublicationStatus.EXPIRED
                    || p == PublicationStatus.WITHDRAWN;
        };
        if (!valid) {
            throw new BusinessConflictException("Invalid lifecycle state combination: " + v + " / " + p);
        }
    }

    public void validateDraftCreation(
            DomainPolicy policy, AnnouncementCategory category, SubjectReference subjectRef,
            AnnouncementContent content, Instant now) {
        ValidationResult result = validator.validate(policy, category, subjectRef, content, ValidationStage.DRAFT, now);
        if (!result.isValid()) {
            throw new BusinessConflictException("Invalid draft content: " + result.violations().getFirst().code());
        }
    }

    public void validateDraftEdit(
            AnnouncementVersion version, long expectedDraftRevision,
            DomainPolicy policy, AnnouncementCategory category, SubjectReference subjectRef,
            AnnouncementContent newContent, Instant now) {
        assertValidDualState(version.verificationStatus(), version.publicationStatus());
        if (version.verificationStatus() != VerificationStatus.DRAFT) {
            throw new BusinessConflictException("Only DRAFT versions can be edited");
        }
        if (version.draftRevision() != expectedDraftRevision) {
            throw new BusinessConflictException("Stale draftRevision");
        }
        validateDraftCreation(policy, category, subjectRef, newContent, now);
    }

    public int validateVersionAllocation(Announcement announcement, long expectedAggregateRevision) {
        if (announcement.aggregateRevision() != expectedAggregateRevision) {
            throw new BusinessConflictException("Stale aggregateRevision");
        }
        int next = announcement.latestCreatedVersion() + 1;
        if (next < 2 || next > 999_999) {
            throw new BusinessConflictException("Version allocation out of bounds: " + next);
        }
        return next;
    }

    public void validateSubmission(
            AnnouncementVersion version, long expectedDraftRevision,
            DomainPolicy policy, AnnouncementCategory category, SubjectReference subjectRef, Instant now) {
        assertValidDualState(version.verificationStatus(), version.publicationStatus());
        if (version.verificationStatus() != VerificationStatus.DRAFT) {
            throw new BusinessConflictException("Only DRAFT versions can be submitted");
        }
        if (version.draftRevision() != expectedDraftRevision) {
            throw new BusinessConflictException("Stale draftRevision");
        }
        ValidationResult result = validator.validate(policy, category, subjectRef, version.content(),
                ValidationStage.SUBMISSION, now);
        if (!result.isValid()) {
            throw new BusinessConflictException(
                    "Submission validation failed: " + result.violations().getFirst().code());
        }
    }

    public void validateVerification(AnnouncementVersion version, String expectedContentFingerprint,
            ActorIdentity verifier) {
        assertValidDualState(version.verificationStatus(), version.publicationStatus());
        if (verifier == null) {
            throw new BusinessConflictException("Trusted verifier identity is required");
        }
        if (version.verificationStatus() != VerificationStatus.PENDING_VERIFICATION) {
            throw new BusinessConflictException("Only PENDING_VERIFICATION versions can be verified");
        }
        if (expectedContentFingerprint == null || !expectedContentFingerprint.equals(version.contentFingerprint())) {
            throw new BusinessConflictException("Content fingerprint mismatch");
        }
    }

    public void validateRejection(AnnouncementVersion version, String reason, ActorIdentity verifier) {
        assertValidDualState(version.verificationStatus(), version.publicationStatus());
        if (verifier == null) {
            throw new BusinessConflictException("Trusted verifier identity is required");
        }
        if (version.verificationStatus() != VerificationStatus.PENDING_VERIFICATION) {
            throw new BusinessConflictException("Only PENDING_VERIFICATION versions can be rejected");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessConflictException("Rejection reason is required");
        }
    }

    public void validateInitialPublication(
            Announcement announcement, AnnouncementVersion version, DomainPolicy policy, Instant now) {
        assertValidDualState(version.verificationStatus(), version.publicationStatus());
        if (announcement.currentlyPublishedVersion() != 0) {
            throw new BusinessConflictException("Announcement already has an active publication");
        }
        if (version.verificationStatus() != VerificationStatus.VERIFIED
                || version.publicationStatus() != PublicationStatus.NOT_PUBLISHED) {
            throw new BusinessConflictException("Only VERIFIED, NOT_PUBLISHED versions can be published");
        }
        if (!new AnnouncementValidity(version.content().expiresAt()).isActiveAt(now)) {
            throw new BusinessConflictException("Cannot publish expired announcement");
        }
    }

    public void validateSupersession(
            Announcement announcement, CurrentPublication current, AnnouncementVersion replacement,
            boolean reconciliationApproved, Instant now) {
        if (current == null) {
            throw new BusinessConflictException("No active CurrentPublication to supersede");
        }
        if (!Objects.equals(announcement.announcementId(), current.announcementId())
                || !Objects.equals(announcement.announcementId(), replacement.announcementId())) {
            throw new BusinessConflictException("Announcement identity mismatch");
        }
        assertValidDualState(replacement.verificationStatus(), replacement.publicationStatus());
        if (replacement.verificationStatus() != VerificationStatus.VERIFIED
                || replacement.publicationStatus() != PublicationStatus.NOT_PUBLISHED) {
            throw new BusinessConflictException("Replacement version must be VERIFIED and NOT_PUBLISHED");
        }
        if (!reconciliationApproved) {
            throw new BusinessConflictException("Reconciliation approval is required for supersession");
        }
        if (!new AnnouncementValidity(replacement.content().expiresAt()).isActiveAt(now)) {
            throw new BusinessConflictException("Cannot supersede with expired announcement");
        }
    }

    public void validateDraftWithdrawal(AnnouncementVersion version, long expectedDraftRevision) {
        assertValidDualState(version.verificationStatus(), version.publicationStatus());
        if (version.verificationStatus() != VerificationStatus.DRAFT) {
            throw new BusinessConflictException("Only DRAFT versions can be withdrawn via draft withdrawal");
        }
        if (version.draftRevision() != expectedDraftRevision) {
            throw new BusinessConflictException("Stale draftRevision");
        }
    }

    public void validatePublishedWithdrawal(
            AnnouncementVersion version, CurrentPublication current, long expectedPublicationRevision, String reason) {
        if (current == null || current.publicationRevision() != expectedPublicationRevision) {
            throw new BusinessConflictException("Stale or missing CurrentPublication");
        }
        assertValidDualState(version.verificationStatus(), version.publicationStatus());
        if (version.publicationStatus() != PublicationStatus.PUBLISHED) {
            throw new BusinessConflictException("Only PUBLISHED versions can be withdrawn");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessConflictException("Withdrawal reason is required");
        }
    }

    public void validateExpiration(
            AnnouncementVersion version, CurrentPublication current, long expectedPublicationRevision, Instant now) {
        if (current == null || current.publicationRevision() != expectedPublicationRevision) {
            throw new BusinessConflictException("Stale or missing CurrentPublication");
        }
        assertValidDualState(version.verificationStatus(), version.publicationStatus());
        if (version.publicationStatus() != PublicationStatus.PUBLISHED) {
            throw new BusinessConflictException("Only PUBLISHED versions can expire");
        }
        if (!new AnnouncementValidity(current.content().expiresAt()).isExpiredAt(now)) {
            throw new BusinessConflictException("Announcement has not reached expiration time");
        }
    }
}
