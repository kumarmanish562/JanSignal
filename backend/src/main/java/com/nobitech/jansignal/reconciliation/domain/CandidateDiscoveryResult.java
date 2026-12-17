package com.nobitech.jansignal.reconciliation.domain;

import java.util.List;
import java.util.Objects;

public record CandidateDiscoveryResult(
        CandidateDiscoveryStatus status,
        ReconciliationCandidate authoritativeCurrent,
        List<ReconciliationCandidate> candidates,
        List<String> discoveryReasons,
        boolean queryLimitsReached,
        boolean ownershipEstablished,
        boolean additionalDiscoveryNeeded) {

    public CandidateDiscoveryResult {
        Objects.requireNonNull(status, "status must not be null");
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        discoveryReasons = discoveryReasons == null ? List.of() : List.copyOf(discoveryReasons);
    }
}
