package com.thub.outpost.founder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST /api/v1/auth/reset-password: the token from the reset email and the new password (same policy as sign-up). */
public record ResetPasswordRequest(
        @NotBlank String token,
        @NotNull @Size(min = 10, message = "must be at least 10 characters") String newPassword) {
}
