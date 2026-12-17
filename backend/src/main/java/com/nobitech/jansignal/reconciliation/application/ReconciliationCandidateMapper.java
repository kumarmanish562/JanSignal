package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.application.AnnouncementMapper;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.announcement.persistence.AnnouncementVersionItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.venue.domain.DomainType;

public final class ReconciliationCandidateMapper {

    private ReconciliationCandidateMapper() {
    }

    public static ReconciliationCandidate fromCurrentPublication(
            CurrentPublicationItem item,
            DomainType domainType,
            String customDomainKey) {
        AnnouncementPriority priority = item.getPriority() == null
                ? AnnouncementPriority.NORMAL
                : AnnouncementPriority.valueOf(item.getPriority());
        AnnouncementCategory category = item.getCategory() == null
                ? AnnouncementCategory.GENERAL
                : AnnouncementCategory.valueOf(item.getCategory());
        AnnouncementContent content = new AnnouncementContent(
                item.getTitle(), item.getMessage(), item.getLocation(),
                item.getScheduledTime(), item.getRequiredAction(),
                priority, "en", item.getDomainAttributes(), item.getExpiresAt());
        SubjectIdentity subjectIdentity = item.getSubjectReference() == null
                ? null
                : SubjectIdentity.from(item.getTenantId(), item.getVenueId(), domainType, customDomainKey,
                        AnnouncementMapper.toDomain(item.getSubjectReference()));
        return new ReconciliationCandidate(
                item.getTenantId(),
                item.getVenueId(),
                item.getAnnouncementId(),
                item.getPublishedVersionNumber(),
                subjectIdentity,
                category,
                content,
                item.getSourceContentFingerprint(),
                VerificationStatus.VERIFIED,
                PublicationStatus.PUBLISHED,
                item.getPublicationRevision(),
                null,
                item.getPublishedAt(),
                item.getExpiresAt());
    }

    public static ReconciliationCandidate fromVersion(
            AnnouncementVersionItem item,
            AnnouncementCategory category,
            SubjectIdentity subjectIdentity) {
        AnnouncementPriority priority = item.getPriority() == null
                ? AnnouncementPriority.NORMAL
                : AnnouncementPriority.valueOf(item.getPriority());
        AnnouncementContent content = new AnnouncementContent(
                item.getTitle(), item.getMessage(), item.getLocation(),
                item.getScheduledTime(), item.getRequiredAction(),
                priority, "en", item.getDomainAttributes(), item.getExpiresAt());
        VerificationStatus verStatus = item.getVerificationStatus() == null
                ? VerificationStatus.DRAFT
                : VerificationStatus.valueOf(item.getVerificationStatus());
        PublicationStatus pubStatus = item.getPublicationStatus() == null
                ? PublicationStatus.NOT_PUBLISHED
                : PublicationStatus.valueOf(item.getPublicationStatus());
        return new ReconciliationCandidate(
                item.getTenantId(),
                item.getVenueId(),
                item.getAnnouncementId(),
                item.getVersionNumber(),
                subjectIdentity,
                category,
                content,
                item.getContentFingerprint(),
                verStatus,
                pubStatus,
                null,
                null,
                item.getCreatedAt(),
                item.getExpiresAt());
    }
}
