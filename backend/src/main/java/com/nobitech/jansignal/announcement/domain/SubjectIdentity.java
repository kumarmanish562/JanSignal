package com.nobitech.jansignal.announcement.domain;

import com.nobitech.jansignal.venue.domain.DomainType;

import java.util.Locale;

public record SubjectIdentity(
        String tenantId,
        String venueId,
        String domainNamespace,
        String subjectType,
        String subjectIdentifier,
        String occurrenceKey
) {
    public SubjectIdentity {
        tenantId = normalizeLower(tenantId, "tenantId");
        venueId = normalizeLower(venueId, "venueId");
        domainNamespace = normalizeUpper(domainNamespace, "domainNamespace");
        subjectType = normalizeUpper(subjectType, "subjectType");
        subjectIdentifier = validateConservative(subjectIdentifier, "subjectIdentifier");
        occurrenceKey = validateConservative(occurrenceKey, "occurrenceKey");
    }

    public static SubjectIdentity from(
            String tenantId,
            String venueId,
            DomainType domainType,
            String customDomainKey,
            SubjectReference ref) {
        if (domainType == null) {
            throw new IllegalArgumentException("domainType must not be null");
        }
        if (ref == null || ref.isGeneral()) {
            throw new IllegalArgumentException("GENERAL announcements do not have a strict SubjectIdentity");
        }
        String ns = domainType == DomainType.CUSTOM
                ? "CUSTOM:" + validateConservative(customDomainKey, "customDomainKey").toUpperCase(Locale.ROOT)
                : domainType.name();
        return new SubjectIdentity(tenantId, venueId, ns, ref.subjectType(), ref.subjectIdentifier(), ref.occurrenceKey());
    }

    private static String normalizeLower(String value, String field) {
        return validateConservative(value, field).toLowerCase(Locale.ROOT);
    }

    private static String normalizeUpper(String value, String field) {
        return validateConservative(value, field).toUpperCase(Locale.ROOT);
    }

    private static String validateConservative(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be null or blank");
        }
        String trimmed = value.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isISOControl(c) || c == '#') {
                throw new IllegalArgumentException(field + " contains disallowed characters");
            }
        }
        return trimmed;
    }
}
