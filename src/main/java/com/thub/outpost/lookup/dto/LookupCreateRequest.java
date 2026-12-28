package com.thub.outpost.lookup.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** POST /api/v1/admin/lookups/{stages|sectors}. sortOrder is optional: left out, the new value goes last. */
public record LookupCreateRequest(
        @NotBlank @Size(max = 100) String name,
        @PositiveOrZero Integer sortOrder) {
}
