package com.nobitech.jansignal.announcement.api.dto.response;

import com.nobitech.jansignal.venue.domain.DomainType;

import java.util.List;

public record PublicVenueResponse(
        String venueName,
        DomainType domainType,
        String qrSlug,
        List<String> supportedLanguages) {
    public PublicVenueResponse {
        supportedLanguages = supportedLanguages == null ? List.of("en") : List.copyOf(supportedLanguages);
    }
}
