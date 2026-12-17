package com.nobitech.jansignal.reconciliation.comparison;

import com.nobitech.jansignal.reconciliation.domain.CanonicalAnnouncementFacts;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

public final class ReconciliationFingerprintService {

    private static final String NAMESPACE = "RECON_FACTS_V1";

    public String fingerprint(CanonicalAnnouncementFacts facts) {
        StringBuilder sb = new StringBuilder();
        appendField(sb, "ns", NAMESPACE);
        appendField(sb, "t", facts.tenantId());
        appendField(sb, "v", facts.venueId());
        appendField(sb, "d", facts.domainNamespace());
        appendField(sb, "st", facts.subjectType());
        appendField(sb, "si", facts.subjectIdentifier());
        appendField(sb, "ok", facts.occurrenceKey());
        appendField(sb, "cat", facts.category().name());
        appendField(sb, "loc", facts.location());
        appendField(sb, "sch", facts.scheduledTime());
        appendField(sb, "act", facts.requiredAction());
        appendField(sb, "pri", facts.priority().name());
        appendField(sb, "exp", facts.expiresAt() == null ? null : facts.expiresAt().toString());
        sb.append("|attrs=").append(facts.domainAttributes().size());
        for (Map.Entry<String, String> e : facts.domainAttributes().entrySet()) {
            appendField(sb, e.getKey(), e.getValue());
        }
        return sha256Hex(sb.toString());
    }

    private void appendField(StringBuilder sb, String key, String value) {
        sb.append('|').append(key).append('=');
        if (value == null) {
            sb.append("<NULL>");
        } else {
            sb.append(value.length()).append(':').append(value);
        }
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
