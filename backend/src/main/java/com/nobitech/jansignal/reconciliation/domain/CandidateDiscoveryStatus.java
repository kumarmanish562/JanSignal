package com.nobitech.jansignal.reconciliation.domain;

public enum CandidateDiscoveryStatus {
    AUTHORITATIVE_FOUND,
    NON_AUTHORITATIVE_ONLY,
    NO_CANDIDATES_OBSERVED,
    BOUNDED_INCOMPLETE,
    INSUFFICIENT_SUBJECT_IDENTITY,
    INCONSISTENT_OWNERSHIP
}
