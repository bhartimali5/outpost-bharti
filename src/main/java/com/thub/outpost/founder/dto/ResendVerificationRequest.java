package com.thub.outpost.founder.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/v1/auth/resend-verification. Only @NotBlank, not @Email: the endpoint answers 200 for any address,
 * and an address that is not an email simply matches no account.
 */
public record ResendVerificationRequest(@NotBlank String email) {
}
