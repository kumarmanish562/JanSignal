package com.nobitech.jansignal.reconciliation.domain;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.venue.domain.DomainType;

import java.time.Instant;
import java.util.Objects;

public record CandidateDiscoveryRequest(
        String tenantId,
        String venueId,
        DomainType domainType,
        String customDomainKey,
        String incomingAnnouncementId,
        int incomingVersionNumber,
        SubjectIdentity subjectIdentity,
        AnnouncementCategory category,
        Instant analyzedAt) {

    public CandidateDiscoveryRequest {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("tenantId must not be blank");
        }
        if (venueId == null || venueId.isBlank()) {
            throw new IllegalArgumentException("venueId must not be blank");
        }
        if (incomingAnnouncementId == null || incomingAnnouncementId.isBlank()) {
            throw new IllegalArgumentException("incomingAnnouncementId must not be blank");
        }
        if (incomingVersionNumber < 1 || incomingVersionNumber > 999_999) {
            throw new IllegalArgumentException("incomingVersionNumber must be between 1 and 999999");
        }
        Objects.requireNonNull(domainType, "domainType must not be null");
        Objects.requireNonNull(category, "category must not be null");
        Objects.requireNonNull(analyzedAt, "analyzedAt must not be null");
    }
}
