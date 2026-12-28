package com.thub.outpost.founder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** PUT /api/v1/me/password: the current password proves it is the owner, then the new one (same policy as sign-up). */
public record ChangePasswordRequest(
        @NotBlank String currentPassword,
        @NotNull @Size(min = 10, message = "must be at least 10 characters") String newPassword) {
}
