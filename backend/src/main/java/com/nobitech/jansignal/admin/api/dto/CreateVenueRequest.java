package com.nobitech.jansignal.admin.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateVenueRequest(
        @NotBlank @Size(max = 36) @Pattern(regexp = "^[a-z0-9-]+$") String venueId,
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 32) String domainType,
        @NotBlank @Size(max = 64) String timezone,
        @NotBlank @Size(max = 16) String defaultLanguage,
        List<String> supportedLanguages,
        @NotBlank @Size(max = 64) @Pattern(regexp = "^[a-z0-9-]+$") String qrOrSlug) {
}
