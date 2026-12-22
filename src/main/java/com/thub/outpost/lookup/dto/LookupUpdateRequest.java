package com.thub.outpost.lookup.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** PUT /api/v1/admin/lookups/{stages|sectors}/{id}: full replace. active = false hides it from the dropdowns. */
public record LookupUpdateRequest(
        @NotBlank @Size(max = 100) String name,
        @NotNull @PositiveOrZero Integer sortOrder,
        @NotNull Boolean active) {
}
