package com.thub.outpost.founder.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/v1/auth/forgot-password. Only @NotBlank, not @Email: the endpoint answers 200 for any address. */
public record ForgotPasswordRequest(@NotBlank String email) {
}
