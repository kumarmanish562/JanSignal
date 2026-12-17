package com.nobitech.jansignal.announcement.domain;

import java.time.Instant;

public record VerificationDecision(
        int versionNumber,
        VerificationStatus status,
        String verifierSubject,
        String contentFingerprint,
        Instant decidedAt,
        String reason) {
    public VerificationDecision {
        if (versionNumber < 1) {
            throw new IllegalArgumentException("versionNumber must be >= 1");
        }
        if (status != VerificationStatus.VERIFIED && status != VerificationStatus.REJECTED) {
            throw new IllegalArgumentException("VerificationDecision status must be VERIFIED or REJECTED");
        }
        if (verifierSubject == null || verifierSubject.isBlank()) {
            throw new IllegalArgumentException("verifierSubject must not be null or blank");
        }
        if (decidedAt == null) {
            throw new IllegalArgumentException("decidedAt must not be null");
        }
    }
}
