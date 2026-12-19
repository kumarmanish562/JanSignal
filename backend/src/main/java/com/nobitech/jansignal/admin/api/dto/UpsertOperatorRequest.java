package com.nobitech.jansignal.admin.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record UpsertOperatorRequest(
        @NotBlank @Size(max = 256) String issuer,
        @NotBlank @Size(max = 128) String subject,
        @NotEmpty Set<String> roles,
        @NotEmpty Set<String> venueIds,
        @NotBlank @Size(max = 24) String status) {
}
