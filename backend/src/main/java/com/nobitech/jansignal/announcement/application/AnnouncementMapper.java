package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationDecision;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.announcement.persistence.AnnouncementItem;
import com.nobitech.jansignal.announcement.persistence.AnnouncementVersionItem;
import com.nobitech.jansignal.common.persistence.SubjectReferenceEmbeddable;
import com.nobitech.jansignal.venue.domain.DomainType;

public final class AnnouncementMapper {

    private AnnouncementMapper() {
    }

    public static SubjectReferenceEmbeddable toEmbeddable(SubjectReference ref) {
        if (ref == null) {
            return null;
        }
        SubjectReferenceEmbeddable emb = new SubjectReferenceEmbeddable();
        emb.setSubjectType(ref.subjectType());
        emb.setSubjectIdentifier(ref.subjectIdentifier());
        emb.setOccurrenceKey(ref.occurrenceKey());
        emb.setDisplayLabel(ref.displayLabel());
        return emb;
    }

    public static SubjectReference toDomain(SubjectReferenceEmbeddable emb) {
        if (emb == null) {
            return null;
        }
        return new SubjectReference(
                emb.getSubjectType(),
                emb.getSubjectIdentifier(),
                emb.getOccurrenceKey(),
                emb.getDisplayLabel());
    }

    public static Announcement toDomain(AnnouncementItem item) {
        return new Announcement(
                item.getAnnouncementId(),
                item.getTenantId(),
                item.getVenueId(),
                DomainType.valueOf(item.getDomainType()),
                AnnouncementCategory.valueOf(item.getCategory()),
                toDomain(item.getSubjectReference()),
                item.getLatestCreatedVersion() == null ? 0 : item.getLatestCreatedVersion(),
                item.getLatestVerifiedVersion() == null ? 0 : item.getLatestVerifiedVersion(),
                item.getCurrentlyPublishedVersion() == null ? 0 : item.getCurrentlyPublishedVersion(),
                item.getAggregateRevision() == null ? 0L : item.getAggregateRevision(),
                item.getPublicationSequence() == null ? 0L : item.getPublicationSequence(),
                item.getCreatedBy(),
                item.getCreatedAt(),
                item.getUpdatedAt());
    }

    public static AnnouncementVersion toDomain(AnnouncementVersionItem item) {
        AnnouncementContent content = new AnnouncementContent(
                item.getTitle(),
                item.getMessage(),
                item.getLocation(),
                item.getScheduledTime(),
                item.getRequiredAction(),
                item.getPriority() == null ? AnnouncementPriority.NORMAL
                        : AnnouncementPriority.valueOf(item.getPriority()),
                item.getLanguage(),
                item.getDomainAttributes(),
                item.getExpiresAt());
        VerificationStatus vStatus = VerificationStatus.valueOf(item.getVerificationStatus());
        PublicationStatus pStatus = PublicationStatus.valueOf(item.getPublicationStatus());
        VerificationDecision decision = null;
        if (vStatus == VerificationStatus.VERIFIED || vStatus == VerificationStatus.REJECTED) {
            decision = new VerificationDecision(
                    item.getVersionNumber(),
                    vStatus,
                    item.getVerifiedBy(),
                    item.getContentFingerprint(),
                    item.getVerifiedAt(),
                    item.getRejectionReason());
        }
        return new AnnouncementVersion(
                item.getAnnouncementId(),
                item.getVersionNumber(),
                content,
                vStatus,
                pStatus,
                item.getContentFingerprint(),
                item.getDraftRevision() == null ? 1L : item.getDraftRevision(),
                decision,
                item.getCreatedBy(),
                item.getCreatedAt());
    }
}
