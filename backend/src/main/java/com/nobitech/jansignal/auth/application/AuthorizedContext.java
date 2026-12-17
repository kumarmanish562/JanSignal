package com.nobitech.jansignal.auth.application;

import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.venue.domain.DomainType;

import java.util.Set;

public record AuthorizedContext(
                ActorIdentity actor,
                String tenantId,
                String venueId,
                DomainType domainType,
                String customDomainKey,
                Set<String> roles,
                long membershipRevision) {
}
