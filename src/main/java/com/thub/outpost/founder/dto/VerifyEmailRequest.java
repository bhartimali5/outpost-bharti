package com.thub.outpost.founder.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/v1/auth/verify: the token from the verification email's link. */
public record VerifyEmailRequest(@NotBlank String token) {
}
