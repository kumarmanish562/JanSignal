package com.nobitech.jansignal.common.persistence;

import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

public final class FingerprintUtils {

    private FingerprintUtils() {
    }

    public static String contentFingerprint(
            String title,
            String message,
            String location,
            String scheduledTime,
            String requiredAction,
            String category,
            String priority,
            Map<String, String> domainAttributes,
            SubjectReferenceEmbeddable subjectRef,
            Instant expiresAt) {
        StringBuilder sb = new StringBuilder();
        appendField(sb, "title", title);
        appendField(sb, "message", message);
        appendField(sb, "location", location);
        appendField(sb, "scheduledTime", scheduledTime);
        appendField(sb, "requiredAction", requiredAction);
        appendField(sb, "category", category);
        appendField(sb, "priority", priority);
        appendField(sb, "expiresAt", expiresAt != null ? DynamoDbKeyFactory.formatUtcTimestamp(expiresAt) : null);

        if (subjectRef != null) {
            appendField(sb, "subjType", subjectRef.getSubjectType());
            appendField(sb, "subjId", subjectRef.getSubjectIdentifier());
            appendField(sb, "occKey", subjectRef.getOccurrenceKey());
        } else {
            appendField(sb, "subj", null);
        }

        if (domainAttributes != null && !domainAttributes.isEmpty()) {
            Map<String, String> sorted = new TreeMap<>(domainAttributes);
            String mapStr = sorted.entrySet().stream()
                    .map(e -> e.getKey() + "=" + (e.getValue() == null ? "" : e.getValue()))
                    .collect(Collectors.joining(","));
            appendField(sb, "domainAttrs", mapStr);
        } else {
            appendField(sb, "domainAttrs", null);
        }
        return DynamoDbKeyFactory.sha256Hex(sb.toString());
    }

    public static String requestFingerprint(String operationType, String tenantId, String venueId, String... parts) {
        StringBuilder sb = new StringBuilder();
        appendField(sb, "op", operationType);
        appendField(sb, "tenantId", tenantId);
        appendField(sb, "venueId", venueId);
        if (parts != null) {
            for (int i = 0; i < parts.length; i++) {
                appendField(sb, "p" + i, parts[i]);
            }
        }
        return DynamoDbKeyFactory.sha256Hex(sb.toString());
    }

    private static void appendField(StringBuilder sb, String name, String value) {
        sb.append(name).append('=').append(value == null ? "<null>" : value).append('|');
    }
}
