package com.nobitech.jansignal.reconciliation.domain;

import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.announcement.validation.DomainPolicy;
import com.nobitech.jansignal.venue.domain.DomainType;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record ReconciliationContext(
        String tenantId,
        String venueId,
        DomainType domainType,
        DomainPolicy domainPolicy,
        SubjectIdentity subjectIdentity,
        ReconciliationCandidate incomingCandidate,
        List<ReconciliationCandidate> existingCandidates,
        Instant analyzedAt) {

    public ReconciliationContext {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("tenantId must not be blank");
        }
        if (venueId == null || venueId.isBlank()) {
            throw new IllegalArgumentException("venueId must not be blank");
        }
        Objects.requireNonNull(domainType, "domainType must not be null");
        Objects.requireNonNull(domainPolicy, "domainPolicy must not be null");
        Objects.requireNonNull(incomingCandidate, "incomingCandidate must not be null");
        Objects.requireNonNull(analyzedAt, "analyzedAt must not be null");

        if (!tenantId.equals(incomingCandidate.tenantId()) || !venueId.equals(incomingCandidate.venueId())) {
            throw new IllegalArgumentException("Incoming candidate must belong to context tenant and venue");
        }

        existingCandidates = existingCandidates == null ? List.of() : List.copyOf(existingCandidates);
        for (ReconciliationCandidate existing : existingCandidates) {
            if (!tenantId.equals(existing.tenantId()) || !venueId.equals(existing.venueId())) {
                throw new IllegalArgumentException("Existing candidate must belong to context tenant and venue");
            }
        }
    }
}
