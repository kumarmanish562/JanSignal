package com.nobitech.jansignal.reconciliation.domain;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record CanonicalAnnouncementFacts(
        String tenantId,
        String venueId,
        String domainNamespace,
        String subjectType,
        String subjectIdentifier,
        String occurrenceKey,
        AnnouncementCategory category,
        String location,
        String scheduledTime,
        String requiredAction,
        AnnouncementPriority priority,
        Instant expiresAt,
        Map<String, String> domainAttributes) {

    public CanonicalAnnouncementFacts {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("tenantId must not be blank");
        }
        if (venueId == null || venueId.isBlank()) {
            throw new IllegalArgumentException("venueId must not be blank");
        }
        if (domainNamespace == null || domainNamespace.isBlank()) {
            throw new IllegalArgumentException("domainNamespace must not be blank");
        }
        Objects.requireNonNull(category, "category must not be null");
        Objects.requireNonNull(priority, "priority must not be null");
        domainAttributes = domainAttributes == null
                ? Map.of()
                : Collections.unmodifiableMap(new TreeMap<>(domainAttributes));
    }
}
