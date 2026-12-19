package com.nobitech.jansignal.admin.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateTenantRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 24) String status) {
}
