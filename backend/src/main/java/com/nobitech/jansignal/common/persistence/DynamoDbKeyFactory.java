package com.nobitech.jansignal.common.persistence;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

public final class DynamoDbKeyFactory {

    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._-]+$");
    private static final Pattern SAFE_ISSUER_PATTERN = Pattern.compile("^[A-Za-z0-9._:/-]+$");
    private static final DateTimeFormatter UTC_MILLIS = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(ZoneOffset.UTC);

    private DynamoDbKeyFactory() {
    }

    public static String validateId(String value, String fieldName, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
        if (value.length() > maxLength || !SAFE_ID_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    fieldName + " contains invalid characters or exceeds length " + maxLength);
        }
        return value;
    }

    public static String normalizeLowerId(String value, String fieldName, int maxLength) {
        return validateId(value, fieldName, maxLength).toLowerCase(Locale.ROOT);
    }

    public static String formatVersion(int versionNumber) {
        if (versionNumber < 1 || versionNumber > 999_999) {
            throw new IllegalArgumentException("versionNumber must be between 1 and 999999, got: " + versionNumber);
        }
        return String.format("%06d", versionNumber);
    }

    public static String formatUtcTimestamp(Instant instant) {
        if (instant == null) {
            throw new IllegalArgumentException("timestamp must not be null");
        }
        return UTC_MILLIS.format(instant);
    }

    public static String sha256Hex(String canonicalInput) {
        if (canonicalInput == null || canonicalInput.isBlank()) {
            throw new IllegalArgumentException("canonicalInput must not be null or blank");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonicalInput.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static DynamoDbKey tenantKey(String tenantId) {
        String t = normalizeLowerId(tenantId, "tenantId", 36);
        return new DynamoDbKey("TENANT#" + t, "META");
    }

    public static DynamoDbKey venueKey(String tenantId, String venueId) {
        String t = normalizeLowerId(tenantId, "tenantId", 36);
        String v = normalizeLowerId(venueId, "venueId", 36);
        return new DynamoDbKey("TENANT#" + t, "VENUE#" + v);
    }

    public static DynamoDbKey publicVenueLookupKey(String qrOrSlug) {
        String slug = normalizeLowerId(qrOrSlug, "qrOrSlug", 64);
        return new DynamoDbKey("PUBVENUE#" + slug, "META");
    }

    public static String validateIssuer(String issuer) {
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("issuer must not be null or blank");
        }
        if (issuer.length() > 256 || !SAFE_ISSUER_PATTERN.matcher(issuer).matches()) {
            throw new IllegalArgumentException("issuer contains invalid characters or exceeds length 256");
        }
        return issuer;
    }

    public static DynamoDbKey operatorMembershipKey(String tenantId, String issuer, String subject) {
        String t = normalizeLowerId(tenantId, "tenantId", 36);
        String iss = validateIssuer(issuer);
        String sub = validateId(subject, "subject", 128);
        return new DynamoDbKey("TENANT#" + t, "OP#" + iss + "#" + sub);
    }

    public static String announcementPk(String tenantId, String venueId, String announcementId) {
        String t = normalizeLowerId(tenantId, "tenantId", 36);
        String v = normalizeLowerId(venueId, "venueId", 36);
        String a = validateId(announcementId, "announcementId", 36);
        return "TENANT#" + t + "#VENUE#" + v + "#ANN#" + a;
    }

    public static DynamoDbKey announcementMetaKey(String tenantId, String venueId, String announcementId) {
        return new DynamoDbKey(announcementPk(tenantId, venueId, announcementId), "META");
    }

    public static DynamoDbKey announcementVersionKey(String tenantId, String venueId, String announcementId,
            int versionNumber) {
        return new DynamoDbKey(announcementPk(tenantId, venueId, announcementId),
                "VERSION#" + formatVersion(versionNumber));
    }

    public static DynamoDbKey currentPublicationKey(String tenantId, String venueId, String announcementId) {
        return new DynamoDbKey(announcementPk(tenantId, venueId, announcementId), "CURRENT");
    }

    public static DynamoDbKey auditEventKey(String tenantId, String venueId, String announcementId, Instant timestamp,
            String eventId) {
        String ts = formatUtcTimestamp(timestamp);
        String eid = validateId(eventId, "eventId", 36);
        return new DynamoDbKey(announcementPk(tenantId, venueId, announcementId), "AUDIT#" + ts + "#" + eid);
    }

    public static DynamoDbKey subjectLockKey(String tenantId, String venueId, String domainType,
            String subjectType, String subjectIdentifier,
            String occurrenceKey, String category) {
        String t = normalizeLowerId(tenantId, "tenantId", 36);
        String v = normalizeLowerId(venueId, "venueId", 36);
        String d = validateId(domainType, "domainType", 32).toUpperCase(Locale.ROOT);
        String st = validateId(subjectType, "subjectType", 32).toUpperCase(Locale.ROOT);
        String si = validateId(subjectIdentifier, "subjectIdentifier", 64);
        String occ = validateId(occurrenceKey, "occurrenceKey", 64);
        String cat = validateId(category, "category", 32).toUpperCase(Locale.ROOT);
        String hash = sha256Hex(d + "|" + st + "|" + si + "|" + occ);
        return new DynamoDbKey("TENANT#" + t + "#VENUE#" + v + "#SUBJLOCK#" + hash, cat);
    }

    public static DynamoDbKey reconciliationKey(String tenantId, String venueId, String reconId) {
        String t = normalizeLowerId(tenantId, "tenantId", 36);
        String v = normalizeLowerId(venueId, "venueId", 36);
        String r = validateId(reconId, "reconId", 36);
        return new DynamoDbKey("TENANT#" + t + "#VENUE#" + v, "RECON#" + r);
    }

    public static DynamoDbKey reconciliationWorkKey(String tenantId, String venueId, String workId) {
        String t = normalizeLowerId(tenantId, "tenantId", 36);
        String v = normalizeLowerId(venueId, "venueId", 36);
        String w = validateId(workId, "workId", 64);
        return new DynamoDbKey("TENANT#" + t + "#VENUE#" + v + "#RECONWORK", "WORK#" + w);
    }

    public static String reconciliationWorkId(
            String tenantId, String venueId, String announcementId, int versionNumber,
            String contentFingerprint, String workType) {
        String t = normalizeLowerId(tenantId, "tenantId", 36);
        String v = normalizeLowerId(venueId, "venueId", 36);
        String a = validateId(announcementId, "announcementId", 36);
        String fp = contentFingerprint == null ? "" : contentFingerprint;
        String wt = workType == null ? "RECONCILE_VERIFIED_VERSION" : workType;
        return "rw-" + sha256Hex(t + "|" + v + "|" + a + "|" + versionNumber + "|" + fp + "|" + wt).substring(0, 24);
    }

    public static DynamoDbKey idempotencyKey(String tenantId, String venueIdOrNull, String operationType,
            String issuer, String subject, String idempotencyKey) {
        String t = normalizeLowerId(tenantId, "tenantId", 36);
        String op = validateId(operationType, "operationType", 32).toUpperCase(Locale.ROOT);
        String iss = validateIssuer(issuer);
        String sub = validateId(subject, "subject", 128);
        String key = validateId(idempotencyKey, "idempotencyKey", 64);
        String callerHash = sha256Hex(iss + "|" + sub);
        String scope = (venueIdOrNull == null || venueIdOrNull.isBlank())
                ? "GLOBAL"
                : "VENUE#" + normalizeLowerId(venueIdOrNull, "venueId", 36);
        return new DynamoDbKey("TENANT#" + t + "#" + scope + "#IDEM#" + op + "#" + callerHash, "KEY#" + key);
    }
}
