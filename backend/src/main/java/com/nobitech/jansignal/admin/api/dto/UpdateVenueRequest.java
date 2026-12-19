package com.nobitech.jansignal.admin.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateVenueRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 32) String domainType,
        @NotBlank @Size(max = 64) String timezone,
        @NotBlank @Size(max = 16) String defaultLanguage,
        List<String> supportedLanguages,
        @NotBlank @Size(max = 24) String status) {
}
