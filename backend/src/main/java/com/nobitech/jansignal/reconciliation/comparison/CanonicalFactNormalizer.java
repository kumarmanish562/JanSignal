package com.nobitech.jansignal.reconciliation.comparison;

import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.reconciliation.domain.CanonicalAnnouncementFacts;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.venue.domain.DomainType;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public final class CanonicalFactNormalizer {

    public CanonicalAnnouncementFacts normalize(
            ReconciliationCandidate candidate,
            DomainType domainType,
            String customDomainKey) {
        String namespace = domainType == DomainType.CUSTOM && customDomainKey != null && !customDomainKey.isBlank()
                ? "CUSTOM:" + customDomainKey.trim()
                : domainType.name();

        SubjectIdentity sub = candidate.subjectIdentity();
        String subjectType = sub == null ? null : normalizeUpper(sub.subjectType());
        String subjectId = sub == null ? null : normalizeText(sub.subjectIdentifier());
        String occurrenceKey = sub == null ? null : normalizeText(sub.occurrenceKey());

        AnnouncementContent c = candidate.content();
        Map<String, String> normalizedAttrs = new TreeMap<>();
        if (c.domainAttributes() != null) {
            for (Map.Entry<String, String> entry : c.domainAttributes().entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isBlank()) {
                    normalizedAttrs.put(normalizeText(entry.getKey()), normalizeText(entry.getValue()));
                }
            }
        }

        return new CanonicalAnnouncementFacts(
                candidate.tenantId(),
                candidate.venueId(),
                namespace,
                subjectType,
                subjectId,
                occurrenceKey,
                candidate.category(),
                normalizeText(c.location()),
                normalizeText(c.scheduledTime()),
                normalizeText(c.requiredAction()),
                c.priority(),
                c.expiresAt(),
                normalizedAttrs);
    }

    public static String normalizeText(String raw) {
        if (raw == null) {
            return null;
        }
        String nfc = Normalizer.normalize(raw, Normalizer.Form.NFC);
        String lineNormalized = nfc.replace("\r\n", "\n").replace('\r', '\n');
        String collapsed = lineNormalized.replaceAll("[ \\t]+", " ").trim();
        return collapsed.isEmpty() ? null : collapsed;
    }

    public static String normalizeUpper(String raw) {
        String normalized = normalizeText(raw);
        return normalized == null ? null : normalized.toUpperCase(Locale.ROOT);
    }
}
